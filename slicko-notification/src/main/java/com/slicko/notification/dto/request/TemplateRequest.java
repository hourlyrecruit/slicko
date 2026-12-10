package com.slicko.notification.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PUT /admin/notification-templates/{templateCode}: subject 1-200, body 1-20,000. */
public record TemplateRequest(
        @NotBlank @Size(min = 1, max = 200) String subjectTemplate,
        @NotBlank @Size(min = 1, max = 20000) String bodyTemplate,
        Boolean activate) {}
