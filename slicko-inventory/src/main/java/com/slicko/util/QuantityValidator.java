
package com.slicko.inventory.util;

public final class QuantityValidator {

    private QuantityValidator() {
        // Utility class - prevent object creation
    }

    /**
     * Validate that quantity is greater than zero.
     */
    public static void validatePositive(Integer quantity) {

        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException(
                "Quantity must be greater than zero."
            );
        }
    }

    /**
     * Validate that quantity is zero or greater.
     */
    public static void validateNonNegative(Integer quantity) {

        if (quantity == null || quantity < 0) {
            throw new IllegalArgumentException(
                "Quantity cannot be negative or null."
            );
        }
    }

    /**
     * Validate initial stock quantity.
     */
    public static void validateInitialStock(Integer quantity) {

        validateNonNegative(quantity);
    }

    /**
     * Validate inventory quantity consistency.
     *
     * totalQuantity = reservedQuantity + availableQuantity
     */
    public static void validateInventory(
        Integer totalQuantity,
        Integer reservedQuantity,
        Integer availableQuantity) {

        validateNonNegative(totalQuantity);
        validateNonNegative(reservedQuantity);
        validateNonNegative(availableQuantity);

        if (reservedQuantity > totalQuantity) {
            throw new IllegalArgumentException(
                "Reserved quantity cannot exceed total quantity."
            );
        }

        if (availableQuantity > totalQuantity) {
            throw new IllegalArgumentException(
                "Available quantity cannot exceed total quantity."
            );
        }

        if (totalQuantity != reservedQuantity + availableQuantity) {
            throw new IllegalArgumentException(
                "Invalid inventory quantity. Total quantity must equal "
                    + "reserved quantity plus available quantity."
            );
        }
    }

    /**
     * Check whether sufficient stock is available.
     */
    public static void validateAvailableStock(
        Integer availableQuantity,
        Integer requestedQuantity) {

        validateNonNegative(availableQuantity);
        validatePositive(requestedQuantity);

        if (requestedQuantity > availableQuantity) {
            throw new IllegalArgumentException(
                "Insufficient stock. Available quantity: "
                    + availableQuantity
            );
        }
    }

    /**
     * Validate stock adjustment quantity.
     */
    public static void validateAdjustmentQuantity(Integer quantity) {

        validatePositive(quantity);
    }

    /**
     * Validate low stock threshold.
     */
    public static void validateLowStockThreshold(Integer threshold) {

        validateNonNegative(threshold);
    }
}
