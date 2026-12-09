package com.slicko.user.dto.request;

import com.slicko.user.enums.AddressType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAddressRequest(
        @Size(max = 40) String label,
        @NotBlank @Size(min = 1, max = 80) String recipientName,
        @NotBlank @Size(min = 1, max = 20) String phone,
        @NotBlank @Size(min = 5, max = 200) String line1,
        @Size(max = 200) String line2,
        @Size(max = 120) String landmark,
        @NotBlank @Size(min = 1, max = 80) String city,
        @NotBlank @Size(min = 1, max = 80) String state,
        @NotBlank @Pattern(regexp = "^[0-9]{4,10}$") String postalCode,
        AddressType addressType,
        Boolean makeDefault
) {}