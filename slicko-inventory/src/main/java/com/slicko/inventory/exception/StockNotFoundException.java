package com.slicko.inventory.exception;

import java.util.UUID;

public class StockNotFoundException extends com.slicko.common.error.NotFoundException {

    public StockNotFoundException(String message) {
        super(message);
    }

    public StockNotFoundException(Long inventoryId) {
        super("Inventory not found with ID: " + inventoryId);
    }

    public StockNotFoundException(UUID productId, UUID sellerId) {
        super("Inventory not found for product ID: " + productId
            + " and seller ID: " + sellerId);
    }

    public StockNotFoundException(UUID sellerId, String sku) {
        super("Inventory not found for seller ID: " + sellerId
            + " and SKU: " + sku);
    }
}
