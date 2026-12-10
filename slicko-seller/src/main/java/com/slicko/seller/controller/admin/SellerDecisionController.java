package com.slicko.seller.controller.admin;

import com.slicko.common.error.ApiResponse;
import com.slicko.seller.dto.request.DecisionRequest;
import com.slicko.seller.dto.request.DeactivateRequest;
import com.slicko.seller.dto.request.DocumentReviewRequest;
import com.slicko.seller.dto.request.RejectRequest;
import com.slicko.seller.dto.request.SuspendRequest;
import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.dto.response.SellerStatusChangeResponse;
import com.slicko.seller.service.DocumentService;
import com.slicko.seller.service.SellerDecisionService;
import com.slicko.seller.util.Actors;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Admin decisions on a seller (F-SELLER-06 to F-SELLER-10). */
@Tag(name = "Seller decisions (admin)", description = "Approve, reject, suspend, reinstate, deactivate sellers. Requires seller.approve.")
@RestController
@RequestMapping("/api/v1/admin/sellers")
@PreAuthorize("hasAuthority('seller.approve')")
public class SellerDecisionController {

    private final SellerDecisionService decisionService;
    private final DocumentService documentService;

    public SellerDecisionController(SellerDecisionService decisionService, DocumentService documentService) {
        this.decisionService = decisionService;
        this.documentService = documentService;
    }

    @Operation(summary = "Approve seller", description = "Requires seller.approve.")
    @PostMapping("/{sellerId}/approve")
    public ApiResponse<SellerStatusChangeResponse> approve(@PathVariable UUID sellerId,
                                                           @AuthenticationPrincipal Jwt jwt,
                                                           @Valid @RequestBody(required = false) DecisionRequest request) {
        return ApiResponse.of(decisionService.approve(sellerId, Actors.from(jwt), request));
    }

    @Operation(summary = "Reject seller", description = "Requires seller.approve.")
    @PostMapping("/{sellerId}/reject")
    public ApiResponse<SellerStatusChangeResponse> reject(@PathVariable UUID sellerId,
                                                          @AuthenticationPrincipal Jwt jwt,
                                                          @Valid @RequestBody RejectRequest request) {
        return ApiResponse.of(decisionService.reject(sellerId, Actors.from(jwt), request));
    }

    @Operation(summary = "Suspend seller", description = "Requires seller.approve.")
    @PostMapping("/{sellerId}/suspend")
    public ApiResponse<SellerStatusChangeResponse> suspend(@PathVariable UUID sellerId,
                                                           @AuthenticationPrincipal Jwt jwt,
                                                           @Valid @RequestBody SuspendRequest request) {
        return ApiResponse.of(decisionService.suspend(sellerId, Actors.from(jwt), request));
    }

    @Operation(summary = "Reinstate seller", description = "Requires seller.approve.")
    @PostMapping("/{sellerId}/reinstate")
    public ApiResponse<SellerStatusChangeResponse> reinstate(@PathVariable UUID sellerId,
                                                             @AuthenticationPrincipal Jwt jwt,
                                                             @Valid @RequestBody(required = false) DecisionRequest request) {
        return ApiResponse.of(decisionService.reinstate(sellerId, Actors.from(jwt), request));
    }

    @Operation(summary = "Deactivate seller", description = "Requires seller.approve.")
    @PostMapping("/{sellerId}/deactivate")
    public ApiResponse<SellerStatusChangeResponse> deactivate(@PathVariable UUID sellerId,
                                                              @AuthenticationPrincipal Jwt jwt,
                                                              @Valid @RequestBody DeactivateRequest request) {
        return ApiResponse.of(decisionService.deactivate(sellerId, Actors.from(jwt), request));
    }

    @Operation(summary = "Review document", description = "Requires seller.approve.")
    @PutMapping("/{sellerId}/documents/{documentId}/review")
    public ApiResponse<DocumentResponse> reviewDocument(@PathVariable UUID sellerId,
                                                        @PathVariable UUID documentId,
                                                        @AuthenticationPrincipal Jwt jwt,
                                                        @Valid @RequestBody DocumentReviewRequest request) {
        return ApiResponse.of(documentService.review(sellerId, documentId, Actors.from(jwt), request));
    }
}
