package com.slicko.user.dto.response;

import java.util.UUID;

public record InternalAddressResponse(
        UUID addressId,
        String recipientName,
        String phone,
        String line1,
        String line2,
        String landmark,
        String city,
        String state,
        String postalCode,
        String countryCode
) {}