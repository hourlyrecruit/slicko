
package com.slicko.inventory.exception;

public class InsufficientStockException extends RuntimeException {

    public InsufficientStockException(String message) {
        super(message);
    }

    public InsufficientStockException(
        Long productId,
        Integer requestedQuantity,
        Integer availableQuantity) {

        super("Insufficient stock for product ID: " + productId
            + ". Requested quantity: " + requestedQuantity
            + ", Available quantity: " + availableQuantity);
    }
}
