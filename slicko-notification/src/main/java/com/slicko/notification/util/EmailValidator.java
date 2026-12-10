package com.slicko.notification.util;

import java.util.regex.Pattern;

/** Syntactic recipient check (F-NOT-01): present, <= 320 chars, local part <= 64, single address, no control characters. */
public final class EmailValidator {
    private static final Pattern EMAIL = Pattern.compile(
            "^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");
    private EmailValidator() {}

    public static boolean isValid(String email) {
        if (email == null || email.isBlank() || email.length() > 320) return false;
        int at = email.indexOf('@');
        if (at < 1 || at > 64) return false;
        return EMAIL.matcher(email).matches();
    }
}
