package com.slicko.seller.controller.internal;

import com.slicko.common.error.ApiResponse;
import com.slicko.seller.dto.request.BulkEligibilityRequest;
import com.slicko.seller.dto.response.EligibilityResponse;
import com.slicko.seller.service.EligibilityService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal eligibility contract (F-SELLER-11). Never routed publicly; the caller allowlist is
 * enforced by InternalCallerFilter and the token by the resource server.
 */
@RestController
@RequestMapping("/internal/v1/sellers")
public class SellerEligibilityController {

    private final EligibilityService eligibilityService;

    public SellerEligibilityController(EligibilityService eligibilityService) {
        this.eligibilityService = eligibilityService;
    }

    @GetMapping("/{sellerId}/eligibility")
    public ApiResponse<EligibilityResponse> bySellerId(@PathVariable UUID sellerId) {
        return ApiResponse.of(eligibilityService.bySellerId(sellerId));
    }

    @GetMapping("/by-user/{authUserId}/eligibility")
    public ApiResponse<EligibilityResponse> byUser(@PathVariable UUID authUserId) {
        return ApiResponse.of(eligibilityService.byAuthUserId(authUserId));
    }

    @PostMapping("/eligibility/bulk")
    public ApiResponse<List<EligibilityResponse>> bulk(@Valid @RequestBody BulkEligibilityRequest request) {
        return ApiResponse.of(eligibilityService.bulk(request.sellerIds()));
    }
}
