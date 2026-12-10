package com.slicko.shipping.enums;

/** Shipment state (shipping-service.md s4.1 / s10.1). */
public enum ShipmentStatus {
    CREATED, PICKED_UP, IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERED, FAILED_DELIVERY, RETURN_TO_ORIGIN, CANCELLED;

    /** Closed shipments cannot have carrier/tracking data edited (F-SHP-02). */
    public boolean isClosedForEdit() { return this == DELIVERED || this == CANCELLED; }

    /** Tracking event code that implies this status, or null when no event maps to it. */
    public TrackingEventCode toEventCode() {
        return switch (this) {
            case PICKED_UP -> TrackingEventCode.PICKED_UP;
            case IN_TRANSIT -> TrackingEventCode.IN_TRANSIT;
            case OUT_FOR_DELIVERY -> TrackingEventCode.OUT_FOR_DELIVERY;
            case DELIVERED -> TrackingEventCode.DELIVERED;
            case FAILED_DELIVERY -> TrackingEventCode.FAILED_DELIVERY;
            case RETURN_TO_ORIGIN -> TrackingEventCode.RETURN_TO_ORIGIN;
            default -> null;
        };
    }
}
