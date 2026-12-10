package com.slicko.order.exception;

import com.slicko.common.error.ErrorCode;

public class CheckoutException extends OrderServiceException {

    public CheckoutException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }

    public static CheckoutException validation(String message) {
        return new CheckoutException(ErrorCode.VALIDATION_FAILED, message);
    }

    public static CheckoutException sellerNotEligible(String message) {
        return new CheckoutException(ErrorCode.VALIDATION_FAILED, message);
    }

    public static CheckoutException insufficientStock(String message) {
        return new CheckoutException(ErrorCode.INSUFFICIENT_STOCK, message);
    }

    public static CheckoutException idempotencyConflict() {
        return new CheckoutException(
            ErrorCode.CONFLICT,
            "Idempotency key was already used with a different request"
        );
    }

    public static CheckoutException dependencyUnavailable(String serviceName) {
        return new CheckoutException(
            ErrorCode.UPSTREAM_UNAVAILABLE,
            serviceName + " service is currently unavailable"
        );
    }
}
