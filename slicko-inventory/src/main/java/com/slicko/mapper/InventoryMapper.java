
package com.slicko.inventory.mapper;

import com.slicko.inventory.dto.response.StockResponse;
import com.slicko.inventory.entity.Inventory;

import org.springframework.stereotype.Component;

@Component
public class InventoryMapper {

    /**
     * Convert Inventory entity into StockResponse DTO.
     */
    public StockResponse toResponse(Inventory inventory) {

        if (inventory == null) {
            return null;
        }

        boolean lowStock =
            inventory.getAvailableQuantity()
                <= inventory.getLowStockThreshold();

        return new StockResponse(
            inventory.getId(),
            inventory.getProductId(),
            inventory.getSellerId(),
            inventory.getSku(),
            inventory.getTotalQuantity(),
            inventory.getReservedQuantity(),
            inventory.getAvailableQuantity(),
            inventory.getLowStockThreshold(),
            lowStock,
            inventory.getActive(),
            inventory.getCreatedAt(),
            inventory.getUpdatedAt()
        );
    }
}
