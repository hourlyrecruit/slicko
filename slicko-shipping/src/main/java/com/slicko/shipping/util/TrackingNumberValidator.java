package com.slicko.shipping.util;

import java.util.regex.Pattern;

/** Tracking number 4-64 alphanumeric with dashes; URL must be http(s) (shipping-service.md F-SHP-02, s6.7). */
public final class TrackingNumberValidator {
    private static final Pattern NUMBER = Pattern.compile("^[A-Za-z0-9-]{4,64}$");
    private static final Pattern URL = Pattern.compile("^https?://\\S+$", Pattern.CASE_INSENSITIVE);
    private TrackingNumberValidator() {}
    public static boolean isValidNumber(String v) { return v != null && NUMBER.matcher(v).matches(); }
    public static boolean isValidUrl(String v) { return v != null && v.length() <= 512 && URL.matcher(v).matches(); }
}
