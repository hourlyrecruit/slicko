package com.slicko.seller.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Registered address of the business (same rules as the User Service address). */
public record AddressRequest(
        @Size(max = 200) String line1,
        @Size(max = 200) String line2,
        @Size(max = 80) String city,
        @Size(max = 80) String state,
        @Pattern(regexp = "^[1-9][0-9]{5}$", message = "postalCode must be a 6-digit Indian PIN code") String postalCode,
        @Pattern(regexp = "^[A-Z]{2}$", message = "countryCode must be a 2-letter ISO code") String countryCode) {
}
