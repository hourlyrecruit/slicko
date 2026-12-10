
package com.slicko.inventory.exception;

public class SellerNotEligibleException extends RuntimeException {

    public SellerNotEligibleException(String message) {
        super(message);
    }

    public SellerNotEligibleException(Long sellerId) {
        super("Seller is not eligible to manage inventory. Seller ID: "
            + sellerId);
    }
}
