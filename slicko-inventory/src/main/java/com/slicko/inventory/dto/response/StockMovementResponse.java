
package com.slicko.inventory.dto.response;

import com.slicko.inventory.enums.AdjustmentReasonCode;
import com.slicko.inventory.enums.MovementType;

import java.time.LocalDateTime;

public record StockMovementResponse(

    Long id,
    Long inventoryId,
    Long productId,
    Long sellerId,
    String sku,
    MovementType movementType,
    Integer quantity,
    String referenceId,
    AdjustmentReasonCode reasonCode,
    String description,
    Long createdBy,
    LocalDateTime createdAt

) {
}
