package com.slicko.inventory.exception;

import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.SlickoException;

import java.util.UUID;

public class SellerNotEligibleException extends SlickoException {

    public SellerNotEligibleException(String message) {
        super(ErrorCode.FORBIDDEN, message);
    }

    public SellerNotEligibleException(UUID sellerId) {
        super(ErrorCode.FORBIDDEN,
            "Seller is not eligible to manage inventory. Seller ID: " + sellerId);
    }
}