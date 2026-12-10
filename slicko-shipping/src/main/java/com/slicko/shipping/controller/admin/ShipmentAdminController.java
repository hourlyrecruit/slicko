package com.slicko.shipping.controller.admin;

import com.slicko.common.error.ApiResponse;
import com.slicko.shipping.dto.request.AdminStatusRequest;
import com.slicko.shipping.dto.request.CreateShipmentRequest;
import com.slicko.shipping.dto.request.TrackingEventRequest;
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

/** Endpoints 7-10: platform shipment search, platform-arranged creation, status transition, admin tracking event. */
@RestController
@RequestMapping("/api/v1/admin/shipments")
public class ShipmentAdminController {
    private final ShipmentService shipmentService;
    private final ShipmentQueryService queries;
    private final TrackingService trackingService;

    public ShipmentAdminController(ShipmentService shipmentService, ShipmentQueryService queries, TrackingService trackingService) {
        this.shipmentService = shipmentService; this.queries = queries; this.trackingService = trackingService;
    }

    /** 7. GET /admin/shipments - permission order.read.all. */
    @GetMapping
    @PreAuthorize("hasAuthority('order.read.all')")
    public PagedResponse<ShipmentSummaryResponse> search(
            @RequestParam(required = false) ShipmentStatus status, @RequestParam(required = false) UUID sellerId,
            @RequestParam(required = false) UUID orderId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.adminSearch(status, sellerId, orderId, page, size);
    }

    /** 8. POST /admin/shipments - create a platform-arranged shipment (permission order.cancel.any). */
    @PostMapping
    @PreAuthorize("hasAuthority('order.cancel.any')")
    public ResponseEntity<ApiResponse<ShipmentResponse>> create(Authentication auth, @Valid @RequestBody CreateShipmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.of(shipmentService.createPlatformArranged(Actor.from(auth), request)));
    }

    /** 9. POST /admin/shipments/{shipmentId}/status - admin status transition (e.g. DELIVERED). */
    @PostMapping("/{shipmentId}/status")
    @PreAuthorize("hasAuthority('order.cancel.any')")
    public ApiResponse<TrackingResultResponse> status(Authentication auth, @PathVariable UUID shipmentId,
                                                      @Valid @RequestBody AdminStatusRequest request) {
        return ApiResponse.of(trackingService.adminStatus(Actor.from(auth), shipmentId, request).body());
    }

    /** 10. POST /admin/shipments/{shipmentId}/tracking - admin tracking event. */
    @PostMapping("/{shipmentId}/tracking")
    @PreAuthorize("hasAuthority('order.cancel.any')")
    public ResponseEntity<ApiResponse<TrackingResultResponse>> tracking(Authentication auth, @PathVariable UUID shipmentId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TrackingEventRequest request) {
        TrackingService.TrackingResult r = trackingService.record(Actor.from(auth), shipmentId, request, idempotencyKey);
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK).body(ApiResponse.of(r.body()));
    }
}
