package com.slicko.notification.exception;

import org.springframework.http.HttpStatus;

/** Error codes documented in notification-service.md (s6). Service-local; slicko-common is not modified. */
public enum NotificationErrorCode {
    TRANSACTIONAL_EMAIL_REQUIRED(HttpStatus.UNPROCESSABLE_ENTITY),
    UNKNOWN_PLACEHOLDER(HttpStatus.UNPROCESSABLE_ENTITY),
    VALIDATION_FAILED(HttpStatus.UNPROCESSABLE_ENTITY),
    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT),
    NOT_FOUND(HttpStatus.NOT_FOUND);

    private final HttpStatus status;
    NotificationErrorCode(HttpStatus status) { this.status = status; }
    public HttpStatus status() { return status; }
}
