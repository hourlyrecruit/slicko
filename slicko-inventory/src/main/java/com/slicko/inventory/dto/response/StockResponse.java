
package com.slicko.inventory.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record StockResponse(

    Long id,
    UUID productId,
    UUID sellerId,
    String sku,
    Integer totalQuantity,
    Integer reservedQuantity,
    Integer availableQuantity,
    Integer lowStockThreshold,
    Boolean lowStock,
    Boolean active,
    LocalDateTime createdAt,
    LocalDateTime updatedAt

) {
}
