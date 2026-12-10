package com.slicko.auth.util;

import java.util.regex.Pattern;

public final class PasswordPolicy {
    private static final int MIN = 10;
    private static final int MAX = 72;
    private static final Pattern UPPER = Pattern.compile("[A-Z]");
    private static final Pattern LOWER = Pattern.compile("[a-z]");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final Pattern SYMBOL = Pattern.compile("[^A-Za-z0-9]");

    private PasswordPolicy() {}

    public static boolean isValid(String password) {
        if (password == null) return false;
        if (password.length() < MIN || password.length() > MAX) return false;
        return UPPER.matcher(password).find()
                && LOWER.matcher(password).find()
                && DIGIT.matcher(password).find()
                && SYMBOL.matcher(password).find();
    }
}