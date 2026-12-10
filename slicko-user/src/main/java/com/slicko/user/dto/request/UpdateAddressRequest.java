package com.slicko.user.dto.request;

import com.slicko.user.enums.AddressType;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateAddressRequest(
        @Size(max = 40) String label,
        @Size(min = 1, max = 80) String recipientName,
        @Size(min = 1, max = 20) String phone,
        @Size(min = 5, max = 200) String line1,
        @Size(max = 200) String line2,
        @Size(max = 120) String landmark,
        @Size(min = 1, max = 80) String city,
        @Size(min = 1, max = 80) String state,
        @Pattern(regexp = "^[0-9]{4,10}$") String postalCode,
        AddressType addressType,
        Boolean makeDefault
) {}