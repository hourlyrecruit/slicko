package com.slicko.shipping.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.shipping.dto.request.CarrierUpdateRequest;
import com.slicko.shipping.dto.request.CreateShipmentRequest;
import com.slicko.shipping.dto.request.DispatchRequest;
import com.slicko.shipping.dto.response.PagedResponse;
import com.slicko.shipping.dto.response.ShipmentResponse;
import com.slicko.shipping.dto.response.ShipmentSummaryResponse;
import com.slicko.shipping.dto.response.TrackingResultResponse;
import com.slicko.shipping.enums.ShipmentStatus;
import com.slicko.shipping.service.Actor;
import com.slicko.shipping.service.ShipmentQueryService;
import com.slicko.shipping.service.ShipmentService;
import com.slicko.shipping.service.TrackingService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Endpoints 1-5 (shipping-service.md s6.1): seller shipment operations, with ADMIN where documented. */
@RestController
@RequestMapping("/api/v1/shipments")
public class SellerShipmentController {
    private final ShipmentService shipmentService;
    private final ShipmentQueryService queries;
    private final TrackingService trackingService;

    public SellerShipmentController(ShipmentService shipmentService, ShipmentQueryService queries, TrackingService trackingService) {
        this.shipmentService = shipmentService; this.queries = queries; this.trackingService = trackingService;
    }

    /** 1. GET /shipments - seller shipment list (own). */
    @GetMapping
    @PreAuthorize("hasRole('SELLER')")
    public PagedResponse<ShipmentSummaryResponse> list(Authentication auth,
            @RequestParam(required = false) ShipmentStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.sellerShipments(Actor.from(auth), status, page, size);
    }

    /** 2. GET /shipments/{shipmentId} - owner seller or ADMIN. */
    @GetMapping("/{shipmentId}")
    @PreAuthorize("hasAnyRole('SELLER','ADMIN','SUPER_ADMIN')")
    public ApiResponse<ShipmentResponse> get(Authentication auth, @PathVariable UUID shipmentId) {
        return ApiResponse.of(queries.get(Actor.from(auth), shipmentId));
    }

    /** 3. POST /shipments - create for own seller-fulfilled order. */
    @PostMapping
    @PreAuthorize("hasRole('SELLER')")
    public ResponseEntity<ApiResponse<ShipmentResponse>> create(Authentication auth, @Valid @RequestBody CreateShipmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.of(shipmentService.createForSeller(Actor.from(auth), request)));
    }

    /** 4. PATCH /shipments/{shipmentId} - update carrier/tracking. */
    @PatchMapping("/{shipmentId}")
    @PreAuthorize("hasAnyRole('SELLER','ADMIN','SUPER_ADMIN')")
    public ApiResponse<ShipmentResponse> updateCarrier(Authentication auth, @PathVariable UUID shipmentId,
                                                       @Valid @RequestBody CarrierUpdateRequest request) {
        return ApiResponse.of(shipmentService.updateCarrier(Actor.from(auth), shipmentId, request));
    }

    /** 5. POST /shipments/{shipmentId}/dispatch - mark picked up / dispatched. */
    @PostMapping("/{shipmentId}/dispatch")
    @PreAuthorize("hasAnyRole('SELLER','ADMIN','SUPER_ADMIN')")
    public ApiResponse<TrackingResultResponse> dispatch(Authentication auth, @PathVariable UUID shipmentId,
                                                        @Valid @RequestBody(required = false) DispatchRequest request) {
        DispatchRequest r = request != null ? request : new DispatchRequest(null, null);
        return ApiResponse.of(trackingService.dispatch(Actor.from(auth), shipmentId, r).body());
    }
}
