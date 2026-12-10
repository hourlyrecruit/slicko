
package com.slicko.catalog.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

@FeignClient(
    name = "seller-service",
    path = "/api/v1/internal/sellers"
)
public interface SellerServiceClient {

    @GetMapping("/{sellerId}/eligibility")
    SellerEligibilityResponse checkSellerEligibility(
        @PathVariable("sellerId") UUID sellerId
    );
}
