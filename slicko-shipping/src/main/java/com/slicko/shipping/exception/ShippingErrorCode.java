package com.slicko.shipping.exception;

import org.springframework.http.HttpStatus;

/** Error codes documented in shipping-service.md (s2, s6). Service-local; slicko-common is not modified. */
public enum ShippingErrorCode {
    FULFILMENT_MODE_NOT_PERMITTED(HttpStatus.FORBIDDEN),
    SELLER_ORDER_NOT_CONFIRMED(HttpStatus.CONFLICT),
    SHIPMENT_ALREADY_EXISTS(HttpStatus.CONFLICT),
    SELLER_ORDER_NOT_FOUND(HttpStatus.NOT_FOUND),
    SHIPMENT_CLOSED(HttpStatus.CONFLICT),
    TRACKING_REQUIRED(HttpStatus.UNPROCESSABLE_ENTITY),
    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT),
    VALIDATION_FAILED(HttpStatus.UNPROCESSABLE_ENTITY),
    VERSION_CONFLICT(HttpStatus.CONFLICT),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    UPSTREAM_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE);

    private final HttpStatus status;
    ShippingErrorCode(HttpStatus status) { this.status = status; }
    public HttpStatus status() { return status; }
}
