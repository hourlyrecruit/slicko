
package com.slicko.catalog.client;

public record SellerEligibilityResponse(
    boolean approved,
    boolean active,
    boolean eligible,
    String message
) {
}
