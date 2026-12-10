
package com.slicko.catalog.util;

public final class TaxCodeValidator {

    private TaxCodeValidator() {
        // Utility class
    }

    public static boolean isValid(String code) {
        return code == null || code.matches("[A-Z0-9]{2,20}");
    }
}
