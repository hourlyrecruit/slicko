package com.slicko.notification.service;

import com.slicko.notification.entity.DeliveryAttempt;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.enums.AttemptStatus;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.exception.NotificationErrorCode;
import com.slicko.notification.exception.NotificationException;
import com.slicko.notification.exception.TemplateRenderException;
import com.slicko.notification.messaging.producer.NotificationEventPublisher;
import com.slicko.notification.repository.DeliveryAttemptRepository;
import com.slicko.notification.repository.NotificationRepository;
import com.slicko.notification.util.MaskingUtil;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delivery through the provider port, attempt recording, retry outcome and admin resend (F-NOT-03, F-NOT-04, F-NOT-07).
 * Each attempt is a separate delivery_attempts row; retrying never creates a new notification row.
 */
@Service
public class DeliveryService {
    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final NotificationRepository notifications;
    private final DeliveryAttemptRepository attempts;
    private final NotificationSender sender;
    private final NotificationEventPublisher publisher;
    private final TemplateResolver resolver;
    private final TemplateRenderer renderer;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final int maxAttempts;

    public DeliveryService(NotificationRepository notifications, DeliveryAttemptRepository attempts, NotificationSender sender,
                           NotificationEventPublisher publisher, TemplateResolver resolver, TemplateRenderer renderer,
                           TransactionTemplate tx, JsonMapper json,
                           @Value("${slicko.notification.retry.max-attempts:5}") int maxAttempts) {
        this.notifications = notifications; this.attempts = attempts; this.sender = sender; this.publisher = publisher;
        this.resolver = resolver; this.renderer = renderer; this.tx = tx; this.json = json; this.maxAttempts = maxAttempts;
    }

    /** One delivery attempt for a PENDING notification. Provider failures are recorded, never thrown. */
    public void deliver(Long notificationId) {
        Notification n = notifications.findById(notificationId).orElse(null);
        if (n == null || n.getStatus() != NotificationStatus.PENDING) return;
        int attemptNumber = attempts.findFirstByNotificationIdOrderByAttemptNumberDesc(n.getId())
                .map(a -> a.getAttemptNumber() + 1).orElse(1);

        long start = System.nanoTime();
        NotificationSender.SendResult result = sender.send(
                new NotificationSender.OutgoingEmail(n.getRecipientEmail(), n.getSubjectRendered(), n.getBodyRendered()));
        int durationMs = (int) ((System.nanoTime() - start) / 1_000_000);

        try {
            tx.executeWithoutResult(status -> record(n, attemptNumber, result, durationMs));
        } catch (DataIntegrityViolationException e) {
            log.info("Attempt {} for notification {} was already recorded by another instance", attemptNumber, n.getPublicId());
        }
    }

    private void record(Notification n, int attemptNumber, NotificationSender.SendResult r, int durationMs) {
        DeliveryAttempt a = new DeliveryAttempt();
        a.setNotificationId(n.getId());
        a.setAttemptNumber(attemptNumber);
        a.setProvider(sender.providerName());
        a.setProviderMessageId(r.providerMessageId());
        a.setStatus(r.success() ? AttemptStatus.SUCCESS : AttemptStatus.FAILURE);
        a.setErrorCode(r.errorCode());
        a.setErrorMessage(r.errorMessage());
        a.setDurationMs(durationMs);
        attempts.saveAndFlush(a);

        Notification fresh = notifications.findById(n.getId()).orElseThrow();
        if (r.success()) {
            fresh.setStatus(NotificationStatus.SENT);
            fresh.setSentAt(Instant.now());
            notifications.save(fresh);
            log.info("Notification {} sent to {} (attempt {})", fresh.getPublicId(), MaskingUtil.maskEmail(fresh.getRecipientEmail()), attemptNumber);
            return;
        }
        boolean exhausted = !r.transientFailure() || attemptNumber >= maxAttempts;
        if (exhausted) {                                          // permanent rejection, or retries exhausted
            fresh.setStatus(NotificationStatus.FAILED);
            notifications.save(fresh);
            publisher.permanentlyFailed(fresh, attemptNumber, r.errorMessage());
            log.warn("Notification {} permanently failed after {} attempt(s): {}", fresh.getPublicId(), attemptNumber, r.errorCode());
        } else {
            log.info("Notification {} attempt {} failed transiently ({}); will retry", fresh.getPublicId(), attemptNumber, r.errorCode());
        }
    }

    /**
     * Admin resend of a FAILED notification: creates a NEW notification row that references the original (resend_of) and
     * reuses its payload, then delivers it. Audited with actor and reason (F-NOT-07).
     */
    public Notification resend(UUID originalPublicId, String reason, UUID actorUserId) {
        Long newId = tx.execute(status -> {
            Notification original = notifications.findByPublicId(originalPublicId)
                    .orElseThrow(() -> new NotificationException(NotificationErrorCode.NOT_FOUND, "Notification not found"));
            if (original.getStatus() != NotificationStatus.FAILED) {
                throw new NotificationException(NotificationErrorCode.INVALID_STATE_TRANSITION,
                        "Only a FAILED notification can be resent (current status: " + original.getStatus() + ")");
            }
            Notification copy = new Notification();
            UUID publicId = UUID.randomUUID();
            copy.setPublicId(publicId);
            copy.setEventId(original.getEventId());
            copy.setEventType(original.getEventType());
            copy.setTemplateCode(original.getTemplateCode());
            copy.setRecipientType(original.getRecipientType());
            copy.setRecipientAuthUserId(original.getRecipientAuthUserId());
            copy.setRecipientEmail(original.getRecipientEmail());
            copy.setDedupeKey("resend:" + publicId);
            copy.setPayload(original.getPayload());
            copy.setResendOf(original.getPublicId());
            copy.setStatus(NotificationStatus.PENDING);
            if (original.getBodyRendered() != null) {
                copy.setSubjectRendered(original.getSubjectRendered());
                copy.setBodyRendered(original.getBodyRendered());
            } else {                                              // the original failed to render: render again
                renderInto(copy, original);
            }
            log.info("AUDIT resend notification={} newNotification={} actor={} reason={}",
                    original.getPublicId(), publicId, actorUserId, reason);
            return notifications.saveAndFlush(copy).getId();
        });
        deliver(newId);
        return notifications.findById(newId).orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private void renderInto(Notification copy, Notification original) {
        Optional<NotificationTemplate> t = resolver.resolve(original.getEventType(), original.getRecipientType());
        if (t.isEmpty()) throw new NotificationException(NotificationErrorCode.INVALID_STATE_TRANSITION, "No active template to render this notification");
        try {
            Map<String, String> vars = original.getPayload() == null ? Map.of() : json.readValue(original.getPayload(), Map.class);
            TemplateRenderer.Rendered r = renderer.render(t.get(), vars);
            copy.setTemplateCode(t.get().getTemplateCode());
            copy.setSubjectRendered(r.subject());
            copy.setBodyRendered(r.body());
        } catch (TemplateRenderException e) {
            throw new NotificationException(NotificationErrorCode.VALIDATION_FAILED, "Cannot render: " + e.getMessage());
        }
    }
}
