package com.slicko.shipping.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.shipping.dto.response.TrackingTimelineResponse;
import com.slicko.shipping.service.Actor;
import com.slicko.shipping.service.ShipmentQueryService;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Endpoint 13: GET /orders/{orderId}/tracking - customer tracking timeline (order owner; SUPPORT/ADMIN). Read-only. */
@RestController
@RequestMapping("/api/v1/orders/{orderId}/tracking")
public class CustomerTrackingController {
    private final ShipmentQueryService queries;

    public CustomerTrackingController(ShipmentQueryService queries) { this.queries = queries; }

    @GetMapping
    @PreAuthorize("hasAnyRole('CUSTOMER','SUPPORT','ADMIN','SUPER_ADMIN')")
    public ApiResponse<TrackingTimelineResponse> tracking(Authentication auth, @PathVariable UUID orderId) {
        return ApiResponse.of(queries.customerTracking(Actor.from(auth), orderId));
    }
}
