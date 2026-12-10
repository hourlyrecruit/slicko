
package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CreateProductVariantRequest;
import com.slicko.catalog.dto.request.UpdateProductVariantRequest;
import com.slicko.catalog.dto.response.ProductVariantResponse;
import com.slicko.catalog.service.ProductVariantService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/seller/products/{productId}/variants")
public class SellerVariantController {

    private final ProductVariantService variantService;

    public SellerVariantController(ProductVariantService variantService) {
        this.variantService = variantService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductVariantResponse create(
        @PathVariable UUID productId,
        @Valid @RequestBody CreateProductVariantRequest request,
        Authentication authentication) {

        return variantService.create(
            productId,
            getSellerId(authentication),
            request
        );
    }

    @GetMapping
    public List<ProductVariantResponse> getByProduct(
        @PathVariable UUID productId,
        Authentication authentication) {

        return variantService.getByProduct(
            productId,
            getSellerId(authentication)
        );
    }

    @GetMapping("/{variantId}")
    public ProductVariantResponse getById(
        @PathVariable UUID productId,
        @PathVariable UUID variantId,
        Authentication authentication) {

        return variantService.getById(
            productId,
            variantId,
            getSellerId(authentication)
        );
    }

    @PutMapping("/{variantId}")
    public ProductVariantResponse update(
        @PathVariable UUID productId,
        @PathVariable UUID variantId,
        @Valid @RequestBody UpdateProductVariantRequest request,
        Authentication authentication) {

        return variantService.update(
            productId,
            variantId,
            getSellerId(authentication),
            request
        );
    }

    @PatchMapping("/{variantId}/default")
    public ProductVariantResponse setDefault(
        @PathVariable UUID productId,
        @PathVariable UUID variantId,
        Authentication authentication) {

        return variantService.setDefault(
            productId,
            variantId,
            getSellerId(authentication)
        );
    }

    @PatchMapping("/{variantId}/deactivate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(
        @PathVariable UUID productId,
        @PathVariable UUID variantId,
        Authentication authentication) {

        variantService.deactivate(
            productId,
            variantId,
            getSellerId(authentication)
        );
    }

    private UUID getSellerId(Authentication authentication) {

        if (authentication != null &&
            authentication.getPrincipal() instanceof Jwt jwt) {

            String sellerId = jwt.getClaimAsString("seller_id");

            if (sellerId != null && !sellerId.isBlank()) {
                return UUID.fromString(sellerId);
            }
        }

        throw new IllegalStateException(
            "Seller ID is missing from authenticated JWT"
        );
    }
}
