package com.slicko.notification.exception;

public class NotificationException extends RuntimeException {
    private final NotificationErrorCode code;
    public NotificationException(NotificationErrorCode code, String message) { super(message); this.code = code; }
    public NotificationErrorCode code() { return code; }
}
