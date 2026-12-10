package com.slicko.seller.controller.admin;

import com.slicko.common.error.ApiResponse;
import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.dto.response.SellerResponse;
import com.slicko.seller.dto.response.SignedUrlResponse;
import com.slicko.seller.dto.response.StatusHistoryResponse;
import com.slicko.seller.enums.SellerStatus;
import com.slicko.seller.service.DocumentService;
import com.slicko.seller.service.SellerQueryService;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Admin read views of sellers, documents and history (F-SELLER-12). */
@Tag(name = "Sellers (admin)", description = "Admin read views of sellers. Requires seller.review or seller.approve.")
@RestController
@RequestMapping("/api/v1/admin/sellers")
@PreAuthorize("hasAuthority('seller.review') or hasAuthority('seller.approve')")
public class SellerAdminController {

    private final SellerQueryService queryService;
    private final DocumentService documentService;

    public SellerAdminController(SellerQueryService queryService, DocumentService documentService) {
        this.queryService = queryService;
        this.documentService = documentService;
    }

    @Operation(summary = "List sellers", description = "Requires seller.review or seller.approve.")
    @GetMapping
    public ApiResponse<List<SellerResponse>> list(@RequestParam(required = false) SellerStatus status,
                                                  @RequestParam(required = false) String query,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size,
                                                  @RequestParam(required = false) String sort) {
        Page<SellerResponse> result = queryService.searchResponses(status, query, page, size, sort);
        return ApiResponse.of(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Operation(summary = "Seller detail", description = "Requires seller.review or seller.approve.")
    @GetMapping("/{sellerId}")
    public ApiResponse<SellerResponse> detail(@PathVariable UUID sellerId) {
        return ApiResponse.of(queryService.adminDetail(sellerId));
    }

    @Operation(summary = "Seller history", description = "Requires seller.review or seller.approve.")
    @GetMapping("/{sellerId}/history")
    public ApiResponse<List<StatusHistoryResponse>> history(@PathVariable UUID sellerId) {
        return ApiResponse.of(queryService.history(sellerId));
    }

    @Operation(summary = "Seller documents", description = "Requires seller.review or seller.approve.")
    @GetMapping("/{sellerId}/documents")
    public ApiResponse<List<DocumentResponse>> documents(@PathVariable UUID sellerId) {
        return ApiResponse.of(documentService.listForSeller(sellerId));
    }

    @Operation(summary = "Signed document URL", description = "Requires seller.review or seller.approve.")
    @GetMapping("/{sellerId}/documents/{documentId}/url")
    public ApiResponse<SignedUrlResponse> signedUrl(@PathVariable UUID sellerId, @PathVariable UUID documentId) {
        return ApiResponse.of(documentService.signedUrl(sellerId, documentId));
    }
}
