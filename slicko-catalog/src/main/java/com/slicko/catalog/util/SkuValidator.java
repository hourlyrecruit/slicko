
package com.slicko.catalog.util;

import java.util.regex.Pattern;

public final class SkuValidator {

    private static final Pattern PATTERN =
        Pattern.compile("^[A-Z0-9][A-Z0-9-]{2,63}$");

    private SkuValidator() {
        // Utility class
    }

    public static boolean isValid(String sku) {
        return sku != null && PATTERN.matcher(sku).matches();
    }
}
