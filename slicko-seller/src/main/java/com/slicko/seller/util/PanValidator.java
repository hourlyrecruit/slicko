package com.slicko.seller.util;

import java.util.regex.Pattern;

/** Format check for an Indian PAN: 5 letters, 4 digits, 1 letter. */
public final class PanValidator {

    private static final Pattern PATTERN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");

    private PanValidator() { }

    public static boolean isValid(String pan) {
        return pan != null && PATTERN.matcher(pan).matches();
    }
}
