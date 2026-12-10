
package com.slicko.inventory.exception;

public class DuplicateStockException extends com.slicko.common.error.ConflictException {

    public DuplicateStockException(String message) {
        super(message);
    }

    public DuplicateStockException(Long productId, Long sellerId) {
        super("Inventory already exists for product ID: " + productId
            + " and seller ID: " + sellerId);
    }
}
