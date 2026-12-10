package com.slicko.notification.mapper;

import com.slicko.notification.dto.response.TemplateResponse;
import com.slicko.notification.entity.NotificationTemplate;
import org.springframework.stereotype.Component;

@Component
public class TemplateMapper {
    public TemplateResponse toResponse(NotificationTemplate t) {
        return new TemplateResponse(t.getTemplateCode(), t.getEventType(), t.getChannel().name(), t.getRecipientType().name(),
                t.getSubjectTemplate(), t.getBodyTemplate(), t.getLocale(), t.getVersion(), t.isActive(), t.getDescription(),
                t.getUpdatedAt());
    }
}
