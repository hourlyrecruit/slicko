package com.slicko.seller.util;

import java.util.regex.Pattern;

/** Format check for an Indian GSTIN: 15 characters, state code + PAN + entity + Z + check digit. */
public final class GstinValidator {

    private static final Pattern PATTERN =
            Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");

    private GstinValidator() { }

    public static boolean isValid(String gstin) {
        return gstin != null && PATTERN.matcher(gstin).matches();
    }
}
