package com.slicko.notification.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TemplateResponse(String templateCode, String eventType, String channel, String recipientType,
                               String subjectTemplate, String bodyTemplate, String locale, int version, boolean active,
                               String description, Instant updatedAt) {}
