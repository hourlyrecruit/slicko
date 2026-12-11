package com.slicko.shipping.controller.internal;

import com.slicko.common.error.ApiResponse;
import com.slicko.shipping.dto.response.ShipmentResponse;
import com.slicko.shipping.exception.ShippingErrorCode;
import com.slicko.shipping.exception.ShippingException;
import com.slicko.shipping.service.ShipmentQueryService;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

/** Endpoint 14: GET /internal/v1/shipments/by-seller-order/{sellerOrderId} - order service only. Token proof is done by the shared filter; this adds the per-endpoint caller rule. */
@RestController
@RequestMapping("/internal/v1/shipments")
public class InternalShipmentController {
    private final ShipmentQueryService queries;
    private final Set<String> allowedCallers;

    public InternalShipmentController(ShipmentQueryService queries,
                                      @Value("${slicko.internal.allowed-callers:slicko-order}") Set<String> allowedCallers) {
        this.queries = queries; this.allowedCallers = allowedCallers;
    }

    @GetMapping("/by-seller-order/{sellerOrderId}")
    public ApiResponse<ShipmentResponse> bySellerOrder(@PathVariable UUID sellerOrderId,
            @RequestHeader(value = "X-Caller-Service", required = false) String caller) {
        if (caller == null || !allowedCallers.contains(caller)) {
            throw new ShippingException(ShippingErrorCode.FORBIDDEN, "Caller is not allowed");
        }
        return ApiResponse.of(queries.bySellerOrder(sellerOrderId));
    }
}
