package com.slicko.inventory.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.inventory.dto.request.ReleaseReservationRequest;
import com.slicko.inventory.dto.request.ReserveRequest;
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

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/inventory")
@Validated
public class InternalInventoryController {

    private final AvailabilityService availabilityService;
    private final ReservationService reservationService;

    public InternalInventoryController(
        AvailabilityService availabilityService,
        ReservationService reservationService
    ) {
        this.availabilityService = availabilityService;
        this.reservationService = reservationService;
    }

    // Internal stock availability check
    @GetMapping("/availability")
    public ResponseEntity<ApiResponse<AvailabilityResponse>> checkAvailability(
        @RequestParam UUID productId,
        @RequestParam UUID sellerId,
        @RequestParam @Min(1) Integer quantity) {

        return ResponseEntity.ok(
            ApiResponse.of(
                availabilityService.checkAvailability(productId, sellerId, quantity)
            )
        );
    }

    // Reserve stock for an order. Idempotency-Key makes a retry safe.
    @PostMapping("/reservations")
    public ResponseEntity<ApiResponse<ReservationResponse>> reserveStock(
        @Valid @RequestBody ReserveRequest request,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(ApiResponse.of(
                reservationService.reserveStock(request, idempotencyKey)
            ));
    }

    // Commit one reservation line after payment, addressed by its public reservation id.
    @PostMapping("/reservations/{reservationId}/commit")
    public ResponseEntity<ApiResponse<ReservationResponse>> commitReservation(
        @PathVariable UUID reservationId) {

        return ResponseEntity.ok(
            ApiResponse.of(reservationService.commitReservation(reservationId))
        );
    }

    // Release one reservation line after cancellation or payment failure.
    @PostMapping("/reservations/{reservationId}/release")
    public ResponseEntity<ApiResponse<ReservationResponse>> releaseReservation(
        @PathVariable UUID reservationId,
        @Valid @RequestBody ReleaseReservationRequest request) {

        return ResponseEntity.ok(
            ApiResponse.of(
                reservationService.releaseReservation(reservationId, request.reason())
            )
        );
    }

    /**
     * Release every active reservation of one order. Used by the order saga when the
     * reserve response was lost (timeout) or could not be read. Safe to call repeatedly:
     * an order with no active reservations returns an empty result.
     */
    @PostMapping("/reservations/by-order/{orderId}/release")
    public ResponseEntity<ApiResponse<ReservationResponse>> releaseByOrder(
        @PathVariable UUID orderId,
        @Valid @RequestBody ReleaseReservationRequest request) {

        return ResponseEntity.ok(
            ApiResponse.of(
                reservationService.releaseReservationsForOrder(orderId, request.reason())
            )
        );
    }

    // Read one reservation by its public id.
    @GetMapping("/reservations/{reservationId}")
    public ResponseEntity<ApiResponse<ReservationResponse>> getReservation(
        @PathVariable UUID reservationId) {

        return ResponseEntity.ok(
            ApiResponse.of(reservationService.getReservation(reservationId))
        );
    }
}
