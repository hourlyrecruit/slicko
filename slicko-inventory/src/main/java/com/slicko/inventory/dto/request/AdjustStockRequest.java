
package com.slicko.inventory.dto.request;

import com.slicko.inventory.enums.AdjustmentReasonCode;
import com.slicko.inventory.enums.MovementType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record AdjustStockRequest(

    @NotNull(message = "Inventory ID is required")
    @Positive(message = "Inventory ID must be positive")
    Long inventoryId,

    @NotNull(message = "Movement type is required")
    MovementType movementType,

    @NotNull(message = "Adjustment quantity is required")
    @Positive(message = "Adjustment quantity must be greater than zero")
    Integer quantity,

    @NotNull(message = "Adjustment reason is required")
    AdjustmentReasonCode reasonCode,

    @NotBlank(message = "Adjustment description is required")
    @Size(max = 500, message = "Description cannot exceed 500 characters")
    String description

) {
}
