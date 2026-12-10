package com.slicko.notification.service;

import com.slicko.notification.dto.request.TemplateRequest;
import com.slicko.notification.dto.response.PagedResponse;
import com.slicko.notification.dto.response.TemplateResponse;
import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.exception.NotificationErrorCode;
import com.slicko.notification.exception.NotificationException;
import com.slicko.notification.mapper.TemplateMapper;
import com.slicko.notification.repository.TemplateRepository;
import com.slicko.notification.util.EventPlaceholders;
import com.slicko.notification.util.PlaceholderParser;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin template maintenance (F-NOT-02, F-NOT-07). An edit creates a NEW version row; history is never mutated, so already
 * sent messages are unaffected. Placeholders must belong to the event's documented payload.
 */
@Service
public class TemplateAdminService {
    private static final Logger log = LoggerFactory.getLogger(TemplateAdminService.class);

    private final TemplateRepository templates;
    private final TemplateMapper mapper;

    public TemplateAdminService(TemplateRepository templates, TemplateMapper mapper) { this.templates = templates; this.mapper = mapper; }

    @Transactional(readOnly = true)
    public PagedResponse<TemplateResponse> list(int page, int size) {
        Pageable pageable = PagedResponse.pageable(page, size, org.springframework.data.domain.Sort.unsorted());
        return PagedResponse.of(templates.findAllByOrderByTemplateCodeAscVersionDesc(pageable).map(mapper::toResponse));
    }

    @Transactional
    public TemplateResponse update(UUID actorId, String templateCode, TemplateRequest r) {
        NotificationTemplate latest = templates.findFirstByTemplateCodeOrderByVersionDesc(templateCode)
                .orElseThrow(() -> new NotificationException(NotificationErrorCode.NOT_FOUND, "Template not found: " + templateCode));
        validate(latest.getEventType(), r.subjectTemplate());
        validate(latest.getEventType(), r.bodyTemplate());

        boolean activate = r.activate() == null || r.activate();
        if (activate) {                                          // exactly one active template per event/channel/audience/locale
            templates.findByEventTypeAndChannelAndRecipientTypeAndLocaleAndActiveTrue(
                    latest.getEventType(), latest.getChannel(), latest.getRecipientType(), latest.getLocale())
                    .ifPresent(current -> { current.setActive(false); templates.saveAndFlush(current); });
        }
        NotificationTemplate next = new NotificationTemplate();
        next.setTemplateCode(latest.getTemplateCode());
        next.setEventType(latest.getEventType());
        next.setChannel(latest.getChannel());
        next.setRecipientType(latest.getRecipientType());
        next.setLocale(latest.getLocale());
        next.setDescription(latest.getDescription());
        next.setSubjectTemplate(r.subjectTemplate());
        next.setBodyTemplate(r.bodyTemplate());
        next.setVersion(latest.getVersion() + 1);
        next.setActive(activate);
        NotificationTemplate saved = templates.saveAndFlush(next);
        log.info("AUDIT template {} versioned to v{} active={} actor={}", templateCode, saved.getVersion(), activate, actorId);
        return mapper.toResponse(saved);
    }

    /** Placeholder syntax and names must exist in the event contract; otherwise 422 UNKNOWN_PLACEHOLDER. */
    private void validate(String eventType, String text) {
        if (PlaceholderParser.hasMalformedToken(text)) {
            throw new NotificationException(NotificationErrorCode.UNKNOWN_PLACEHOLDER, "Invalid placeholder syntax");
        }
        for (String name : PlaceholderParser.placeholders(text)) {
            if (!EventPlaceholders.isAllowed(eventType, name)) {
                throw new NotificationException(NotificationErrorCode.UNKNOWN_PLACEHOLDER,
                        "Unknown placeholder '" + name + "' for event " + eventType);
            }
        }
    }
}
