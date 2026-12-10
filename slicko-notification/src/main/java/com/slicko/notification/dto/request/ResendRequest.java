package com.slicko.notification.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /admin/notifications/{notificationId}/resend. */
public record ResendRequest(@NotBlank @Size(max = 500) String reason) {}
