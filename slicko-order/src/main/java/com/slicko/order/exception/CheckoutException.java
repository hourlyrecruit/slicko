package com.slicko.order.exception;

import org.springframework.http.HttpStatus;

public class CheckoutException extends OrderServiceException {

    public CheckoutException(
        ErrorCode errorCode,
        String message,
        HttpStatus status
    ) {
        super(errorCode, message, status);
    }

    public static CheckoutException validation(String message) {
        return new CheckoutException(
            ErrorCode.CHECKOUT_VALIDATION_FAILED,
            message,
            HttpStatus.UNPROCESSABLE_ENTITY
        );
    }

    public static CheckoutException sellerNotEligible(String message) {
        return new CheckoutException(
            ErrorCode.SELLER_NOT_ELIGIBLE,
            message,
            HttpStatus.UNPROCESSABLE_ENTITY
        );
    }

    public static CheckoutException insufficientStock(String message) {
        return new CheckoutException(
            ErrorCode.INSUFFICIENT_STOCK,
            message,
            HttpStatus.CONFLICT
        );
    }

    public static CheckoutException idempotencyConflict() {
        return new CheckoutException(
            ErrorCode.IDEMPOTENCY_KEY_REUSED,
            "Idempotency key was already used with a different request",
            HttpStatus.CONFLICT
        );
    }

    public static CheckoutException dependencyUnavailable(
        String serviceName
    ) {
        return new CheckoutException(
            ErrorCode.DOWNSTREAM_SERVICE_UNAVAILABLE,
            serviceName + " service is currently unavailable",
            HttpStatus.SERVICE_UNAVAILABLE
        );
    }
}
