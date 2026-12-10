
package com.slicko.inventory.controller.internal;

import com.slicko.inventory.dto.request.ReserveRequest;
import com.slicko.inventory.dto.request.ReleaseReservationRequest;
import com.slicko.inventory.dto.response.AvailabilityResponse;
import com.slicko.inventory.dto.response.ReservationResponse;
import com.slicko.inventory.service.AvailabilityService;
import com.slicko.inventory.service.ReservationService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/v1/inventory")
@Validated
public class InternalInventoryController {

    private final AvailabilityService availabilityService;
    private final ReservationService reservationService;

    public InternalInventoryController(
        AvailabilityService availabilityService,
        ReservationService reservationService) {
        this.availabilityService = availabilityService;
        this.reservationService = reservationService;
    }

    // Internal stock availability check
    @GetMapping("/availability")
    public ResponseEntity<AvailabilityResponse> checkAvailability(
        @RequestParam @Min(1) Long productId,
        @RequestParam @Min(1) Long sellerId,
        @RequestParam @Min(1) Integer quantity) {

        AvailabilityResponse response =
            availabilityService.checkAvailability(
                productId,
                sellerId,
                quantity
            );

        return ResponseEntity.ok(response);
    }

    // Reserve stock for an order
    @PostMapping("/reservations")
    public ResponseEntity<ReservationResponse> reserveStock(
        @Valid @RequestBody ReserveRequest request) {

        ReservationResponse response =
            reservationService.reserveStock(request);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    // Commit reserved stock after successful payment/order confirmation
    @PostMapping("/reservations/{orderId}/commit")
    public ResponseEntity<ReservationResponse> commitReservation(
        @PathVariable @Min(1) Long orderId) {

        ReservationResponse response =
            reservationService.commitReservation(orderId);

        return ResponseEntity.ok(response);
    }

    // Release reserved stock after cancellation or payment failure
    @PostMapping("/reservations/{orderId}/release")
    public ResponseEntity<ReservationResponse> releaseReservation(
        @PathVariable @Min(1) Long orderId,
        @Valid @RequestBody ReleaseReservationRequest request) {

        ReservationResponse response =
            reservationService.releaseReservation(
                orderId,
                request.reason()
            );

        return ResponseEntity.ok(response);
    }

    // Get reservation details by order ID
    @GetMapping("/reservations/{orderId}")
    public ResponseEntity<ReservationResponse> getReservation(
        @PathVariable @Min(1) Long orderId) {

        ReservationResponse response =
            reservationService.getReservation(orderId);

        return ResponseEntity.ok(response);
    }
}
