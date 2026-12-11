
package com.slicko.inventory.exception;

import java.util.UUID;

public class DuplicateStockException extends com.slicko.common.error.ConflictException {

    public DuplicateStockException(String message) {
        super(message);
    }

    public DuplicateStockException(UUID productId, UUID sellerId) {
        super("Inventory already exists for product ID: " + productId
            + " and seller ID: " + sellerId);
    }
}
