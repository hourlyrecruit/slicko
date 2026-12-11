package com.slicko.inventory.exception;

import java.util.UUID;

public class ReservationNotActiveException extends com.slicko.common.error.InvalidStateTransitionException {

    public ReservationNotActiveException(String message) {
        super(message);
    }

    public ReservationNotActiveException(UUID reservationId) {
        super("Reservation not found. Reservation ID: " + reservationId);
    }

    public ReservationNotActiveException(UUID reservationId, String status) {
        super("Reservation ID: " + reservationId
            + " is not active. Current status: " + status);
    }
}
