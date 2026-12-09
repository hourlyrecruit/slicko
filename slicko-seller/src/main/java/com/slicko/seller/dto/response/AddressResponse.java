package com.slicko.seller.dto.response;

public record AddressResponse(String line1, String line2, String city, String state,
                              String postalCode, String countryCode) {
}
