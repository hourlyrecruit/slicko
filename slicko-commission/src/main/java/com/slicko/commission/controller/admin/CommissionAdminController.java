package com.slicko.commission.controller.admin;

import com.slicko.commission.domain.enums.CommissionStatus;
import com.slicko.commission.dto.request.AdjustmentRequest;
import com.slicko.commission.dto.response.AdjustmentResponse;
import com.slicko.commission.dto.response.CommissionResponse;
import com.slicko.commission.service.AdjustmentService;
import com.slicko.commission.service.CommissionQueryService;
import com.slicko.commission.util.PageRequests;
import com.slicko.commission.config.Access;
import com.slicko.common.error.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Endpoints 8 to 10. */
@RestController
@RequestMapping("/api/v1/admin")
public class CommissionAdminController {

    private final CommissionQueryService commissions;
    private final AdjustmentService adjustments;

    public CommissionAdminController(CommissionQueryService commissions, AdjustmentService adjustments) {
        this.commissions = commissions;
        this.adjustments = adjustments;
    }

    @GetMapping("/commissions")
    @PreAuthorize(Access.COMMISSION_READ)
    public ApiResponse<List<CommissionResponse>> list(
            @RequestParam(required = false) UUID sellerId,
            @RequestParam(required = false) CommissionStatus status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        var pageable = PageRequests.of(page, size, sort, "calculatedAt",
            Set.of("calculatedAt", "commissionAmountPaise", "grossAmountPaise"));
        return PageRequests.response(commissions.list(sellerId, status, from, to, pageable));
    }

    @GetMapping("/commissions/{sellerOrderId}")
    @PreAuthorize(Access.COMMISSION_READ)
    public ApiResponse<CommissionResponse> detail(@PathVariable UUID sellerOrderId) {
        return ApiResponse.of(commissions.bySellerOrder(sellerOrderId));
    }

    @PostMapping("/commission-adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Access.COMMISSION_MANAGE)
    public ApiResponse<AdjustmentResponse> adjust(@AuthenticationPrincipal Jwt jwt,
                                                  @Valid @RequestBody AdjustmentRequest request) {
        return ApiResponse.of(adjustments.createManual(request, UUID.fromString(jwt.getSubject())));
    }
}
