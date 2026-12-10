
package com.slicko.inventory.exception;

public class ReservationNotActiveException extends RuntimeException {

    public ReservationNotActiveException(String message) {
        super(message);
    }

    public ReservationNotActiveException(Long reservationId) {
        super("Reservation is not active. Reservation ID: " + reservationId);
    }

    public ReservationNotActiveException(
        Long reservationId,
        String status) {

        super("Reservation ID: " + reservationId
            + " is not active. Current status: " + status);
    }
}
