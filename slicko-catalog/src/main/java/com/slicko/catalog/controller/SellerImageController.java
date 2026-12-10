
package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CreateProductImageRequest;
import com.slicko.catalog.dto.request.ReorderImagesRequest;
import com.slicko.catalog.dto.response.ProductImageResponse;
import com.slicko.catalog.service.ImageService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/seller/products/{productId}/images")
public class SellerImageController {

    private final ImageService imageService;
    private final com.slicko.catalog.util.CurrentSellerResolver sellerResolver;

    public SellerImageController(ImageService imageService,
                                com.slicko.catalog.util.CurrentSellerResolver sellerResolver) {
        this.imageService = imageService;
        this.sellerResolver = sellerResolver;
    }

    // Add product image metadata
    @PostMapping
    public ResponseEntity<ProductImageResponse> addImage(
        @PathVariable UUID productId,
        @Valid @RequestBody CreateProductImageRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {

        UUID sellerId = sellerResolver.resolve();

        ProductImageResponse response = imageService.addImage(
            productId,
            sellerId,
            request
        );

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    // Get all images for a seller's product
    @GetMapping
    public ResponseEntity<List<ProductImageResponse>> getProductImages(
        @PathVariable UUID productId,
        @AuthenticationPrincipal Jwt jwt
    ) {

        UUID sellerId = sellerResolver.resolve();

        return ResponseEntity.ok(
            imageService.getProductImages(productId, sellerId)
        );
    }

    // Set primary image
    @PatchMapping("/{imageId}/primary")
    public ResponseEntity<ProductImageResponse> setPrimaryImage(
        @PathVariable UUID productId,
        @PathVariable UUID imageId,
        @AuthenticationPrincipal Jwt jwt
    ) {

        UUID sellerId = sellerResolver.resolve();

        return ResponseEntity.ok(
            imageService.setPrimaryImage(
                productId,
                imageId,
                sellerId
            )
        );
    }

    // Reorder product images
    @PutMapping("/order")
    public ResponseEntity<Void> reorderImages(
        @PathVariable UUID productId,
        @Valid @RequestBody ReorderImagesRequest request,
        @AuthenticationPrincipal org.springframework.security.oauth2.jwt.Jwt jwt
    ) {

        UUID sellerId = sellerResolver.resolve();

        imageService.reorderImages(
            productId,
            sellerId,
            request.imageIds()
        );

        return ResponseEntity.noContent().build();
    }

    // Delete product image
    @DeleteMapping("/{imageId}")
    public ResponseEntity<Void> deleteImage(
        @PathVariable UUID productId,
        @PathVariable UUID imageId,
        @AuthenticationPrincipal Jwt jwt
    ) {

        UUID sellerId = sellerResolver.resolve();

        imageService.deleteImage(
            productId,
            imageId,
            sellerId
        );

        return ResponseEntity.noContent().build();
    }

}
