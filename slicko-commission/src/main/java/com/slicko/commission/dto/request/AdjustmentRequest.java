package com.slicko.commission.dto.request;

import com.slicko.commission.domain.enums.AdjustmentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Manual correction. Positive pays the seller more, negative less. The seller comes from the commission row. */
public record AdjustmentRequest(
    @NotNull UUID sellerOrderId,
    @NotNull AdjustmentType adjustmentType,
    @NotNull Long amountPaise,
    @NotBlank @Size(max = 255) String reason) {
}
