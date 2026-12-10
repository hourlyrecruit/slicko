package com.slicko.notification.service;

/** Provider port (notification-service.md F-NOT-03): the email provider can be replaced (PD-27). */
public interface NotificationSender {
    record OutgoingEmail(String to, String subject, String htmlBody) {}

    /**
     * @param transientFailure true for timeouts / 5xx (retried); false for a permanent rejection (invalid address, blocked)
     */
    record SendResult(boolean success, String providerMessageId, String errorCode, String errorMessage, boolean transientFailure) {
        public static SendResult ok(String id) { return new SendResult(true, id, null, null, false); }
        public static SendResult transientError(String code, String msg) { return new SendResult(false, null, code, msg, true); }
        public static SendResult permanentError(String code, String msg) { return new SendResult(false, null, code, msg, false); }
    }

    String providerName();

    /** One attempt per invocation. Must not throw for provider failures; classify them in the result. */
    SendResult send(OutgoingEmail email);
}
