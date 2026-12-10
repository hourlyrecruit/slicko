package com.slicko.cart.client;

import com.slicko.common.error.ApiResponse;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(
    name = "slicko-inventory",
    url = "${slicko.services.inventory-url:http://localhost:8085}"
)
public interface InventoryClient {

    @GetMapping("/internal/v1/inventory/availability")
    ApiResponse<List<InventoryAvailabilityResponse>> getAvailability(
        @RequestParam("skus") String skus
    );

}
