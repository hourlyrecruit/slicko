package com.slicko.shipping.enums;

/** Allowlist of tracking event codes (shipping-service.md s4.2 / F-SHP-04). */
public enum TrackingEventCode {
    PICKED_UP, IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERED, FAILED_DELIVERY, RETURN_TO_ORIGIN;

    /** Status implied by the event. */
    public ShipmentStatus toStatus() { return ShipmentStatus.valueOf(name()); }
}
