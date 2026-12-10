package com.slicko.user.dto.response;

import com.slicko.user.enums.AddressType;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AddressResponse(
        UUID addressId,
        String label,
        String recipientName,
        String phone,
        String line1,
        String line2,
        String landmark,
        String city,
        String state,
        String postalCode,
        String countryCode,
        AddressType addressType,
        boolean isDefault,
        OffsetDateTime createdAt
) {}