package com.slicko.notification.service;

import com.slicko.notification.entity.DeliveryAttempt;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.entity.ProcessedEvent;
import com.slicko.notification.enums.AttemptStatus;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.enums.RecipientType;
import com.slicko.notification.enums.SkipReason;
import com.slicko.notification.exception.TemplateRenderException;
import com.slicko.notification.repository.DeliveryAttemptRepository;
import com.slicko.notification.repository.NotificationRepository;
import com.slicko.notification.repository.ProcessedEventRepository;
import com.slicko.notification.util.EmailValidator;
import com.slicko.notification.util.MaskingUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * F-NOT-01: consume an event and create one notification per intended recipient.
 * Flow: processed_events -> deduplicate (eventId:recipient:templateCode) -> resolve template -> render -> insert
 * (PENDING) -> commit -> attempt delivery -> record outcome. Recipient details come from the payload (no runtime lookups).
 */
@Service
public class EventNotificationService {
    private static final Logger log = LoggerFactory.getLogger(EventNotificationService.class);
    static final String GROUP = "notification-service";
    private static final int DEDUPE_MAX = 160;

    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final ProcessedEventRepository processed;
    private final NotificationRepository notifications;
    private final DeliveryAttemptRepository attempts;
    private final TemplateResolver resolver;
    private final TemplateRenderer renderer;
    private final PreferenceService preferences;
    private final DeliveryService delivery;

    public EventNotificationService(JsonMapper json, TransactionTemplate tx, ProcessedEventRepository processed,
                                    NotificationRepository notifications, DeliveryAttemptRepository attempts,
                                    TemplateResolver resolver, TemplateRenderer renderer, PreferenceService preferences,
                                    DeliveryService delivery) {
        this.json = json; this.tx = tx; this.processed = processed; this.notifications = notifications; this.attempts = attempts;
        this.resolver = resolver; this.renderer = renderer; this.preferences = preferences; this.delivery = delivery;
    }

    /** Handles one raw event. Throws on a malformed envelope or an unavailable database (-> retry, then DLT; offset not committed). */
    @SuppressWarnings("unchecked")
    public void process(String rawEvent) {
        Map<String, Object> env;
        try {
            env = json.readValue(rawEvent, Map.class);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Malformed event: not valid JSON");
        }
        String eventType = str(env.get("eventType"));
        UUID eventId;
        try {
            eventId = UUID.fromString(str(env.get("eventId")));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Malformed event: eventId missing or invalid");
        }
        if (eventType == null) throw new IllegalArgumentException("Malformed event: eventType missing");
        List<EventCatalog.Rule> rules = EventCatalog.rulesFor(eventType);
        if (rules.isEmpty()) return;                                    // event type not mapped to a notification
        if (!(env.get("payload") instanceof Map<?, ?> p)) {
            throw new IllegalArgumentException("Malformed event: payload missing for " + eventType);
        }
        Map<String, Object> payload = (Map<String, Object>) p;

        final Map<String, Object> envelope = env;
        final UUID id = eventId;
        List<Long> toDeliver;
        try {
            toDeliver = tx.execute(status -> create(envelope, id, eventType, str(envelope.get("aggregateId")), payload, rules));
        } catch (DataIntegrityViolationException e) {
            log.info("Duplicate delivery of event {} resolved by a unique key; nothing sent", eventId);
            return;
        }
        if (toDeliver != null) toDeliver.forEach(delivery::deliver);   // outside the DB transaction (provider may be slow)
    }

    private List<Long> create(Map<String, Object> env, UUID eventId, String eventType, String aggregateId,
                              Map<String, Object> payload, List<EventCatalog.Rule> rules) {
        List<Long> toDeliver = new ArrayList<>();
        if (processed.existsByConsumerGroupAndEventId(GROUP, eventId)) return toDeliver;   // duplicate / replay
        processed.saveAndFlush(new ProcessedEvent(GROUP, eventId, eventType, aggregateId));

        Map<String, String> vars = variables(env, eventId, eventType, payload);
        for (EventCatalog.Rule rule : rules) {
            RecipientType type = rule.recipientType();
            String email = resolveEmail(type, payload);
            UUID userId = resolveUserId(type, payload);
            Optional<NotificationTemplate> template = resolver.resolve(eventType, type);
            String templateCode = template.map(NotificationTemplate::getTemplateCode).orElse(eventType + "_" + type.name());
            String dedupeKey = dedupeKey(eventId, email == null ? "none" : email, templateCode);
            if (notifications.existsByDedupeKey(dedupeKey)) continue;                       // duplicate: no second email

            Notification n = new Notification();
            n.setPublicId(UUID.randomUUID());
            n.setEventId(eventId);
            n.setEventType(eventType);
            n.setTemplateCode(template.isPresent() ? templateCode : null);
            n.setRecipientType(type);
            n.setRecipientAuthUserId(userId);
            n.setRecipientEmail(email == null ? "unknown" : email);
            n.setDedupeKey(dedupeKey);
            n.setPayload(json.writeValueAsString(vars));

            DeliveryAttempt renderFailure = null;
            if (!EmailValidator.isValid(email)) {
                n.setStatus(NotificationStatus.SKIPPED);
                n.setSkipReason(SkipReason.INVALID_RECIPIENT);
                log.warn("Skipped {} for {}: invalid or missing recipient email", eventType, type);
            } else if (template.isEmpty()) {
                n.setStatus(NotificationStatus.SKIPPED);
                n.setSkipReason(SkipReason.TEMPLATE_NOT_FOUND);
                log.error("ALERT: no active template for event {} recipient {} - notification skipped", eventType, type);
            } else if (!preferences.allows(userId, rule.category())) {
                n.setStatus(NotificationStatus.SKIPPED);
                n.setSkipReason(SkipReason.PREFERENCE_OFF);
            } else {
                try {
                    TemplateRenderer.Rendered r = renderer.render(template.get(), vars);
                    n.setSubjectRendered(r.subject());
                    n.setBodyRendered(r.body());
                } catch (TemplateRenderException e) {
                    n.setStatus(NotificationStatus.FAILED);                                  // names the variable
                    renderFailure = new DeliveryAttempt();
                    renderFailure.setAttemptNumber(1);
                    renderFailure.setProvider("INTERNAL");
                    renderFailure.setStatus(AttemptStatus.FAILURE);
                    renderFailure.setErrorCode("RENDER_ERROR");
                    renderFailure.setErrorMessage(truncate(e.getMessage(), 500));
                    log.warn("Render failed for {} {}: {}", eventType, type, e.getMessage());
                }
            }
            n = notifications.saveAndFlush(n);
            if (renderFailure != null) {
                renderFailure.setNotificationId(n.getId());
                attempts.save(renderFailure);
            }
            if (n.getStatus() == NotificationStatus.PENDING) toDeliver.add(n.getId());
            log.info("Notification {} {} for {} to {}", n.getPublicId(), n.getStatus(), eventType, MaskingUtil.maskEmail(email));
        }
        return toDeliver;
    }

    // ---- package-visible helpers (unit-tested) ----------------------------------------------------------------

    /** eventId + ':' + recipientEmail + ':' + templateCode; a SHA-256 digest is substituted only when it would not fit 160. */
    static String dedupeKey(UUID eventId, String recipientEmail, String templateCode) {
        String key = eventId + ":" + recipientEmail.toLowerCase() + ":" + templateCode;
        if (key.length() <= DEDUPE_MAX) return key;
        try {
            return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Recipient email comes from the event payload only. A bare "email" field is trusted for CUSTOMER recipients only. */
    static String resolveEmail(RecipientType type, Map<String, Object> payload) {
        List<String> keys = new ArrayList<>(List.of(type.name().toLowerCase() + "Email", "recipientEmail"));
        if (type == RecipientType.CUSTOMER) keys.add("email");
        for (String k : keys) {
            String v = str(payload.get(k));
            if (v != null && !v.isBlank()) return v.trim();
        }
        return null;
    }

    static UUID resolveUserId(RecipientType type, Map<String, Object> payload) {
        List<String> keys = switch (type) {
            case CUSTOMER -> List.of("customerAuthUserId", "userId", "authUserId");
            case SELLER -> List.of("sellerAuthUserId", "authUserId");
            case ADMIN -> List.of("adminAuthUserId");
            case SUPPORT -> List.of("supportAuthUserId");
        };
        for (String k : keys) {
            try {
                String v = str(payload.get(k));
                if (v != null) return UUID.fromString(v);
            } catch (IllegalArgumentException ignored) { /* not a UUID: try the next field */ }
        }
        return null;
    }

    /** Template variables: scalar payload fields (secrets removed) plus the envelope fields. */
    static Map<String, String> variables(Map<String, Object> env, UUID eventId, String eventType, Map<String, Object> payload) {
        Map<String, String> vars = new LinkedHashMap<>();
        payload.forEach((k, v) -> {
            if (v == null || v instanceof Map || v instanceof Iterable) return;          // scalars only
            if (k.matches("(?i).*(password|token|secret|otp).*")) return;                // payloads contain no secrets
            vars.put(k, v.toString());
        });
        vars.put("eventId", eventId.toString());
        vars.put("eventType", eventType);
        if (env.get("occurredAt") != null) vars.put("occurredAt", env.get("occurredAt").toString());
        return vars;
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }
    private static String truncate(String s, int max) { return s == null ? null : (s.length() > max ? s.substring(0, max) : s); }
}
