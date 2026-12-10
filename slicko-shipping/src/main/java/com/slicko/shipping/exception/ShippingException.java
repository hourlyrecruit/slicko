package com.slicko.shipping.exception;

public class ShippingException extends RuntimeException {
    private final ShippingErrorCode code;
    public ShippingException(ShippingErrorCode code, String message) { super(message); this.code = code; }
    public ShippingErrorCode code() { return code; }
}
