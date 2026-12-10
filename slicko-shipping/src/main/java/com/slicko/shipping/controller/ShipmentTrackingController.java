package com.slicko.shipping.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.shipping.dto.request.TrackingEventRequest;
import com.slicko.shipping.dto.response.TrackingResultResponse;
import com.slicko.shipping.service.Actor;
import com.slicko.shipping.service.TrackingService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Endpoint 6: POST /shipments/{shipmentId}/tracking - add a tracking event (owner seller, ADMIN). */
@RestController
@RequestMapping("/api/v1/shipments/{shipmentId}/tracking")
public class ShipmentTrackingController {
    private final TrackingService trackingService;

    public ShipmentTrackingController(TrackingService trackingService) { this.trackingService = trackingService; }

    /** 201 with the event and current status; a duplicate delivery returns 200 with the existing event. */
    @PostMapping
    @PreAuthorize("hasAnyRole('SELLER','ADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<TrackingResultResponse>> add(Authentication auth, @PathVariable UUID shipmentId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TrackingEventRequest request) {
        TrackingService.TrackingResult r = trackingService.record(Actor.from(auth), shipmentId, request, idempotencyKey);
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK).body(ApiResponse.of(r.body()));
    }
}
