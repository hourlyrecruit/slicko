package com.slicko.notification.util;

/** Emails are masked in logs; bodies are never logged (notification-service.md s9). */
public final class MaskingUtil {
    private MaskingUtil() {}

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) return "***";
        int at = email.indexOf('@');
        if (at <= 0) return "***";
        return email.charAt(0) + "***" + email.substring(at);
    }
}
