package com.slicko.shipping.exception;

/** 409 INVALID_STATE_TRANSITION (status never regresses; delivery requires prior dispatch). */
public class ShipmentStateException extends ShippingException {
    public ShipmentStateException(String message) { super(ShippingErrorCode.INVALID_STATE_TRANSITION, message); }
}
