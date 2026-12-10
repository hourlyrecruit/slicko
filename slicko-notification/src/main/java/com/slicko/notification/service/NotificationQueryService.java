package com.slicko.notification.service;

import com.slicko.notification.dto.response.NotificationResponse;
import com.slicko.notification.dto.response.PagedResponse;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.exception.NotificationErrorCode;
import com.slicko.notification.exception.NotificationException;
import com.slicko.notification.mapper.NotificationMapper;
import com.slicko.notification.repository.NotificationRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Notification history (F-NOT-06). A user only ever reaches their own notifications; admin search is audited. */
@Service
public class NotificationQueryService {
    private static final Logger log = LoggerFactory.getLogger(NotificationQueryService.class);

    private final NotificationRepository notifications;
    private final NotificationMapper mapper;

    public NotificationQueryService(NotificationRepository notifications, NotificationMapper mapper) {
        this.notifications = notifications; this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PagedResponse<NotificationResponse> myHistory(UUID userId, String type, NotificationStatus status, int page, int size) {
        Specification<Notification> spec = (root, q, cb) -> cb.equal(root.get("recipientAuthUserId"), userId);
        return search(spec, type, status, page, size);
    }

    @Transactional(readOnly = true)
    public PagedResponse<NotificationResponse> adminSearch(UUID actorId, String type, NotificationStatus status, int page, int size) {
        log.info("AUDIT admin notification search actor={} type={} status={}", actorId, type, status);
        return search((root, q, cb) -> cb.conjunction(), type, status, page, size);
    }

    /** Owner or admin only; any other user gets 404 (no existence leak). */
    @Transactional(readOnly = true)
    public NotificationResponse get(UUID callerId, boolean admin, UUID notificationId) {
        Notification n = notifications.findByPublicId(notificationId)
                .orElseThrow(() -> new NotificationException(NotificationErrorCode.NOT_FOUND, "Notification not found"));
        if (!admin && !callerId.equals(n.getRecipientAuthUserId())) {
            throw new NotificationException(NotificationErrorCode.NOT_FOUND, "Notification not found");
        }
        return mapper.toDetail(n);
    }

    private PagedResponse<NotificationResponse> search(Specification<Notification> base, String type, NotificationStatus status,
                                                       int page, int size) {
        if (type != null && !type.isBlank() && !EventCatalog.isKnownEventType(type)) {
            throw new NotificationException(NotificationErrorCode.VALIDATION_FAILED, "Unknown event type: " + type);
        }
        Specification<Notification> spec = base;
        if (type != null && !type.isBlank()) spec = spec.and((root, q, cb) -> cb.equal(root.get("eventType"), type));
        if (status != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
        return PagedResponse.of(notifications.findAll(spec, PagedResponse.pageable(page, size, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(mapper::toListItem));
    }
}
