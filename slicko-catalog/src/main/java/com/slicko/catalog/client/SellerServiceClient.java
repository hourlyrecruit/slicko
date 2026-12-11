package com.slicko.catalog.client;

import com.slicko.common.error.ApiResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

/**
 * Internal seller-eligibility client.
 *
 * <p>The seller service wraps every response in the common
 * {@code {data, meta}} envelope, so each method returns
 * {@code ApiResponse<SellerEligibilityResponse>} and callers read
 * {@code .data()}. Returning the payload type directly made Feign fail to
 * decode the envelope, which checkout validation silently treated as
 * "seller not eligible".
 *
 * <p>The service name must match the seller service's registered application
 * name ({@code slicko-seller}); it previously said {@code seller-service},
 * which no instance registers under, so the load balancer found no servers.
 */
@FeignClient(
    name = "slicko-seller",
    path = "/internal/v1/sellers"
)
public interface SellerServiceClient {

    @GetMapping("/{sellerId}/eligibility")
    ApiResponse<SellerEligibilityResponse> checkSellerEligibility(
        @PathVariable("sellerId") UUID sellerId
    );

    @GetMapping("/by-user/{authUserId}/eligibility")
    ApiResponse<SellerEligibilityResponse> checkSellerEligibilityByUser(
        @PathVariable("authUserId") UUID authUserId
    );
}
