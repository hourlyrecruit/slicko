package com.slicko.notification.service;

import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.enums.Channel;
import com.slicko.notification.enums.RecipientType;
import com.slicko.notification.repository.TemplateRepository;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Looks up the active template by (event_type, channel, recipient_type, locale) - F-NOT-02. */
@Component
public class TemplateResolver {
    private final TemplateRepository templates;
    private final String locale;

    public TemplateResolver(TemplateRepository templates, @Value("${slicko.notification.default-locale:en-IN}") String locale) {
        this.templates = templates; this.locale = locale;
    }

    public Optional<NotificationTemplate> resolve(String eventType, RecipientType recipientType) {
        return templates.findByEventTypeAndChannelAndRecipientTypeAndLocaleAndActiveTrue(eventType, Channel.EMAIL, recipientType, locale);
    }
}
