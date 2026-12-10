package com.slicko.shipping.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Tracking dedupe key: sha256(shipmentId + ':' + eventCode + ':' + carrierTimestamp), or, when the caller supplies a key,
 * sha256(shipmentId + ':key:' + suppliedKey) (shipping-service.md s4.2, F-SHP-04). 64 hex chars (column is 140).
 */
public final class DedupeKeyFactory {
    private DedupeKeyFactory() {}

    public static String forTracking(UUID shipmentId, String eventCode, Instant carrierTimestamp, String suppliedKey) {
        String raw = (suppliedKey != null && !suppliedKey.isBlank())
                ? shipmentId + ":key:" + suppliedKey.trim()
                : shipmentId + ":" + eventCode + ":" + carrierTimestamp;
        return sha256(raw);
    }

    static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
