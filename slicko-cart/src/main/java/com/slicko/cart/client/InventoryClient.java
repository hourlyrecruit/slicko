package com.slicko.cart.client;

import com.slicko.common.error.ApiResponse;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.UUID;

@FeignClient(
    name = "slicko-inventory",
    url = "${slicko.services.inventory-url:http://localhost:8085}"
)
public interface InventoryClient {

    // One stock line. The inventory service answers 404 when no stock row exists
    // for this product and seller; the caller maps that to UNKNOWN availability.
    @GetMapping("/internal/v1/inventory/availability")
    ApiResponse<InventoryAvailabilityResponse> getAvailability(
        @RequestParam("productId") UUID productId,
        @RequestParam("sellerId") UUID sellerId,
        @RequestParam("quantity") Integer quantity
    );

}
