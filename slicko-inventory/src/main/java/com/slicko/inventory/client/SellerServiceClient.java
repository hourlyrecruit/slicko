
package com.slicko.inventory.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;
import java.util.UUID;

@FeignClient(
    name = "slicko-seller",
    path = "/internal/v1/sellers"
)
public interface SellerServiceClient {

    /**
     * Fetch seller details using Seller ID.
     */
    @GetMapping("/{sellerId}")
    Map<String, Object> getSellerById(
        @PathVariable("sellerId") UUID sellerId
    );

    /**
     * Check whether the seller is active.
     */
    @GetMapping("/{sellerId}/status")
    Map<String, Object> getSellerStatus(
        @PathVariable("sellerId") UUID sellerId
    );

    /**
     * Check whether the seller is eligible to manage inventory.
     */
    @GetMapping("/{sellerId}/eligibility")
    Map<String, Object> checkSellerEligibility(
        @PathVariable("sellerId") UUID sellerId
    );
}
