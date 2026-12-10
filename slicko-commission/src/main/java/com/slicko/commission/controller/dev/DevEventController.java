package com.slicko.commission.controller.dev;

import com.slicko.commission.dto.event.OrderCancelledPayload;
import com.slicko.commission.dto.event.RefundCompletedPayload;
import com.slicko.commission.dto.event.SellerOrderConfirmedPayload;
import com.slicko.commission.service.AdjustmentService;
import com.slicko.commission.service.CommissionPostingService;
import com.slicko.commission.service.CommissionQueryService;
import com.slicko.commission.service.EarningsEligibilityService;
import com.slicko.common.error.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.context.annotation.Profile;

import java.time.Instant;
import java.util.UUID;

/** LOCAL PROFILE ONLY. Stands in for the Order, Shipping and Payment events so Swagger can create data. */
@RestController
@Profile("local")
@RequestMapping("/api/v1/dev/events")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
public class DevEventController {

    private final CommissionPostingService posting;
    private final EarningsEligibilityService eligibility;
    private final AdjustmentService adjustments;
    private final CommissionQueryService queries;

    public DevEventController(CommissionPostingService posting, EarningsEligibilityService eligibility,
                              AdjustmentService adjustments, CommissionQueryService queries) {
        this.posting = posting;
        this.eligibility = eligibility;
        this.adjustments = adjustments;
        this.queries = queries;
    }

    @PostMapping("/seller-order-confirmed")
    public ApiResponse<Object> confirmed(@RequestBody SellerOrderConfirmedPayload payload) {
        posting.post(payload, Instant.now());
        return ApiResponse.of(queries.bySellerOrder(payload.sellerOrderId()));
    }

    @PostMapping("/delivered/{sellerOrderId}")
    public ApiResponse<Object> delivered(@PathVariable UUID sellerOrderId) {
        eligibility.markDelivered(sellerOrderId, Instant.now());
        return ApiResponse.of(queries.bySellerOrder(sellerOrderId));
    }

    @PostMapping("/refund-completed")
    public ApiResponse<Object> refund(@RequestBody RefundCompletedPayload payload) {
        adjustments.applyRefund(payload);
        return ApiResponse.of(queries.bySellerOrder(payload.sellerOrderId()));
    }

    @PostMapping("/order-cancelled")
    public ApiResponse<Object> cancelled(@RequestBody OrderCancelledPayload payload) {
        adjustments.applyCancellation(payload);
        return ApiResponse.of("processed");
    }
}
