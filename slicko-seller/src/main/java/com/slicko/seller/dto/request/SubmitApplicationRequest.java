package com.slicko.seller.dto.request;

import com.slicko.seller.enums.BusinessType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Body of POST /api/v1/sellers/apply (F-SELLER-01). */
public record SubmitApplicationRequest(
        @NotBlank @Size(min = 2, max = 120) String businessName,
        @Size(max = 160) String legalName,
        @NotNull BusinessType businessType,
        @NotBlank @Email @Size(max = 320) String contactEmail,
        @NotBlank @Pattern(regexp = "^\\+?[0-9]{8,15}$", message = "contactPhone must be 8 to 15 digits, optional +") String contactPhone,
        @Email @Size(max = 320) String supportEmail,
        String gstin,
        String pan,
        @Valid AddressRequest address,
        @PositiveOrZero Long annualTurnoverPaise,
        @Size(max = 200) String categoryFocus,
        @Valid List<DocumentRequest> documents) {
}
