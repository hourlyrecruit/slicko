package com.slicko.seller.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.seller.dto.request.UpdateSellerRequest;
import com.slicko.seller.dto.response.SellerResponse;
import com.slicko.seller.service.SellerQueryService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own seller profile and status (F-SELLER-03, F-SELLER-04). */
@RestController
@RequestMapping("/api/v1/sellers/me")
public class SellerProfileController {

    private final SellerQueryService queryService;

    public SellerProfileController(SellerQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public ApiResponse<SellerResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.of(queryService.ownProfile(SellerApplicationController.subject(jwt)));
    }

    @PutMapping
    public ApiResponse<SellerResponse> update(@AuthenticationPrincipal Jwt jwt,
                                              @Valid @RequestBody UpdateSellerRequest request) {
        return ApiResponse.of(queryService.updateOwnProfile(SellerApplicationController.subject(jwt), request));
    }
}
