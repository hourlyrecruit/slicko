
package com.slicko.inventory.dto.response;

import java.time.LocalDateTime;

public record StockResponse(

    Long id,
    Long productId,
    Long sellerId,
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
