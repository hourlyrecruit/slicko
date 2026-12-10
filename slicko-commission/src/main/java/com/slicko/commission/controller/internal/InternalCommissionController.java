package com.slicko.commission.controller.internal;

import com.slicko.commission.dto.response.CommissionResponse;
import com.slicko.commission.service.CommissionQueryService;
import com.slicko.common.error.ApiResponse;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Endpoint 18. Not routed by the gateway; the caller allowlist is checked by InternalCallerFilter. */
@RestController
@RequestMapping("/internal/v1/commissions")
public class InternalCommissionController {

    private final CommissionQueryService commissions;

    public InternalCommissionController(CommissionQueryService commissions) {
        this.commissions = commissions;
    }

    @GetMapping("/by-seller-order/{sellerOrderId}")
    @Parameter(name = "X-Caller-Service", in = ParameterIn.HEADER, required = true, example = "order-service")
    public ApiResponse<CommissionResponse> bySellerOrder(@PathVariable UUID sellerOrderId) {
        return ApiResponse.of(commissions.bySellerOrder(sellerOrderId));
    }
}
