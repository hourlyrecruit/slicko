
package com.slicko.inventory.exception;

public class StockNotFoundException extends com.slicko.common.error.NotFoundException {

    public StockNotFoundException(String message) {
        super(message);
    }

    public StockNotFoundException(Long inventoryId) {
        super("Inventory not found with ID: " + inventoryId);
    }

    public StockNotFoundException(Long productId, Long sellerId) {
        super("Inventory not found for product ID: " + productId
            + " and seller ID: " + sellerId);
    }
}
