package com.slicko.seller.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of POST /api/v1/admin/sellers/{sellerId}/deactivate (F-SELLER-10). */
public record DeactivateRequest(@NotBlank @Size(max = 500) String reason) {
}
