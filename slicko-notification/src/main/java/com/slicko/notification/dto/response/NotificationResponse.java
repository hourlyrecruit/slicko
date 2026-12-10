package com.slicko.notification.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/** History item. The body is included only on the single-notification endpoint; resendOf only on resent messages. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NotificationResponse(UUID notificationId, String eventType, String templateCode, String subject, String status,
                                   String skipReason, Instant sentAt, Instant createdAt, UUID resendOf, String body) {}
