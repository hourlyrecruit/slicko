
package com.slicko.catalog.util;

import java.text.Normalizer;
import java.util.Locale;

public final class Slugger {

    private Slugger() {
        // Utility class
    }

    public static String slugify(String value) {

        if (value == null || value.isBlank()) {
            return "";
        }

        return Normalizer.normalize(value, Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("^-|-$", "");
    }
}
