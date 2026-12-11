
package com.slicko.inventory.service;

import com.slicko.inventory.dto.response.AvailabilityResponse;
import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.exception.StockNotFoundException;
import com.slicko.inventory.repository.InventoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AvailabilityService {

    private final InventoryRepository inventoryRepository;

    public AvailabilityService(
        InventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse checkAvailability(
        UUID productId,
        UUID sellerId,
        Integer requestedQuantity) {

        if (requestedQuantity == null || requestedQuantity <= 0) {
            throw new IllegalArgumentException(
                "Requested quantity must be greater than zero");
        }

        Inventory inventory = inventoryRepository
            .findByProductIdAndSellerId(productId, sellerId)
            .orElseThrow(() ->
                new StockNotFoundException(productId, sellerId));

        int available = inventory.getAvailableQuantity();

        boolean isAvailable =
            Boolean.TRUE.equals(inventory.getActive())
                && available >= requestedQuantity;

        return new AvailabilityResponse(
            inventory.getProductId(),
            inventory.getSellerId(),
            inventory.getSku(),
            requestedQuantity,
            available,
            isAvailable
        );
    }
}
