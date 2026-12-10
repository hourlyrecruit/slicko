package com.slicko.seller.dto.request;

import com.slicko.seller.enums.FulfilmentType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of PUT /api/v1/sellers/me (F-SELLER-04). */
public record UpdateSellerRequest(
        @NotBlank @Size(min = 2, max = 120) String businessName,
        @Size(max = 160) String legalName,
        @NotBlank @Email @Size(max = 320) String contactEmail,
        @NotBlank @Pattern(regexp = "^\\+?[0-9]{8,15}$", message = "contactPhone must be 8 to 15 digits, optional +") String contactPhone,
        @Email @Size(max = 320) String supportEmail,
        String gstin,
        String pan,
        @Valid AddressRequest address,
        FulfilmentType fulfilmentType) {
}
