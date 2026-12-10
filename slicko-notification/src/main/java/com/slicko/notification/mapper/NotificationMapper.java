package com.slicko.notification.mapper;

import com.slicko.notification.dto.response.NotificationResponse;
import com.slicko.notification.dto.response.PreferenceResponse;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.entity.NotificationPreference;
import org.springframework.stereotype.Component;

@Component
public class NotificationMapper {
    public NotificationResponse toListItem(Notification n) {
        return new NotificationResponse(n.getPublicId(), n.getEventType(), n.getTemplateCode(), n.getSubjectRendered(),
                n.getStatus().name(), n.getSkipReason() == null ? null : n.getSkipReason().name(), n.getSentAt(),
                n.getCreatedAt(), n.getResendOf(), null);
    }

    public NotificationResponse toDetail(Notification n) {
        return new NotificationResponse(n.getPublicId(), n.getEventType(), n.getTemplateCode(), n.getSubjectRendered(),
                n.getStatus().name(), n.getSkipReason() == null ? null : n.getSkipReason().name(), n.getSentAt(),
                n.getCreatedAt(), n.getResendOf(), n.getBodyRendered());
    }

    public PreferenceResponse toResponse(NotificationPreference p) {
        return new PreferenceResponse(p.isEmailTransactional(), p.isEmailMarketing(), p.isOrderUpdates(), p.isProductUpdates());
    }
}
