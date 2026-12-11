package com.slicko.inventory.exception;

import java.util.UUID;

public class InsufficientStockException extends com.slicko.common.error.InsufficientStockException {

    public InsufficientStockException(String message) {
        super(message);
    }

    public InsufficientStockException(
        UUID productId,
        Integer requestedQuantity,
        Integer availableQuantity) {

        super("Insufficient stock for product ID: " + productId
            + ". Requested quantity: " + requestedQuantity
            + ", Available quantity: " + availableQuantity);
    }

    public InsufficientStockException(
        String sku,
        Integer requestedQuantity,
        Integer availableQuantity) {

        super("Insufficient stock for SKU: " + sku
            + ". Requested quantity: " + requestedQuantity
            + ", Available quantity: " + availableQuantity);
    }
}
