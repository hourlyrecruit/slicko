package com.slicko.catalog.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;

/**
 * Eligibility payload the seller service returns under the common envelope:
 * {@code {"data": { ...this... }, "meta": {...}}}.
 * The record itself is the {@code data} object, so the Feign client must
 * unwrap the envelope; see {@link SellerServiceClient}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SellerEligibilityResponse(
        UUID sellerId,
        String status,
        boolean eligible,
        String fulfilmentType,
        List<String> reasons
) {
}
