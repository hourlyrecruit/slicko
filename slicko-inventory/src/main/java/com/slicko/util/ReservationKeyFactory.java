
package com.slicko.inventory.util;

import java.util.UUID;

public final class ReservationKeyFactory {

    private static final String RESERVATION_PREFIX = "RSV";
    private static final String MOVEMENT_PREFIX = "MOV";
    private static final String IDEMPOTENCY_PREFIX = "IDM";

    private ReservationKeyFactory() {
        // Utility class - prevent object creation
    }

    /**
     * Generate a unique reservation reference.
     *
     * Example: RSV-a1b2c3d4-...
     */
    public static String generateReservationKey() {

        return RESERVATION_PREFIX + "-" + UUID.randomUUID();
    }

    /**
     * Generate a unique stock movement reference.
     *
     * Example: MOV-a1b2c3d4-...
     */
    public static String generateMovementKey() {

        return MOVEMENT_PREFIX + "-" + UUID.randomUUID();
    }

    /**
     * Generate a new idempotency key.
     *
     * Example: IDM-a1b2c3d4-...
     */
    public static String generateIdempotencyKey() {

        return IDEMPOTENCY_PREFIX + "-" + UUID.randomUUID();
    }

    /**
     * Return the supplied idempotency key if valid.
     * Otherwise, generate a new key.
     */
    public static String getOrGenerateIdempotencyKey(
        String idempotencyKey) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return generateIdempotencyKey();
        }

        return idempotencyKey.trim();
    }

    /**
     * Validate an existing idempotency key.
     */
    public static void validateIdempotencyKey(String idempotencyKey) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException(
                "Idempotency key cannot be null or empty."
            );
        }

        if (idempotencyKey.length() > 100) {
            throw new IllegalArgumentException(
                "Idempotency key cannot exceed 100 characters."
            );
        }
    }
}
