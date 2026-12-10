package com.slicko.seller.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.seller.dto.request.DocumentRequest;
import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.service.DocumentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** The caller's own document metadata (F-SELLER-02). */
@Tag(name = "Seller documents", description = "The caller's own document metadata.")
@RestController
@RequestMapping("/api/v1/sellers/me/documents")
public class SellerDocumentController {

    private final DocumentService documentService;

    public SellerDocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @Operation(summary = "Add document", description = "Authenticated.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentResponse> add(@AuthenticationPrincipal Jwt jwt,
                                             @Valid @RequestBody DocumentRequest request) {
        return ApiResponse.of(documentService.add(SellerApplicationController.subject(jwt), request));
    }

    @Operation(summary = "List documents", description = "Authenticated.")
    @GetMapping
    public ApiResponse<List<DocumentResponse>> list(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.of(documentService.listOwn(SellerApplicationController.subject(jwt)));
    }

    @Operation(summary = "Remove document", description = "Authenticated.")
    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID documentId) {
        documentService.remove(SellerApplicationController.subject(jwt), documentId);
    }
}
