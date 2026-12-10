
package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.SaveProductAttributeValueRequest;
import com.slicko.catalog.dto.response.ProductAttributeValueResponse;
import com.slicko.catalog.service.ProductAttributeValueService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/seller/products/{productId}/attributes")
public class ProductAttributeValueController {

    private final ProductAttributeValueService service;

    public ProductAttributeValueController(
        ProductAttributeValueService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductAttributeValueResponse save(
        @PathVariable UUID productId,
        @Valid @RequestBody SaveProductAttributeValueRequest request,
        Authentication authentication) {

        UUID sellerId = getSellerId(authentication);

        return service.save(productId, sellerId, request);
    }

    @GetMapping
    public List<ProductAttributeValueResponse> getByProduct(
        @PathVariable UUID productId,
        Authentication authentication) {

        UUID sellerId = getSellerId(authentication);

        return service.getByProduct(productId, sellerId);
    }

    @PutMapping("/{attributeId}")
    public ProductAttributeValueResponse update(
        @PathVariable UUID productId,
        @PathVariable UUID attributeId,
        @Valid @RequestBody SaveProductAttributeValueRequest request,
        Authentication authentication) {

        UUID sellerId = getSellerId(authentication);

        return service.update(
            productId,
            sellerId,
            attributeId,
            request
        );
    }

    @DeleteMapping("/{attributeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
        @PathVariable UUID productId,
        @PathVariable UUID attributeId,
        Authentication authentication) {

        UUID sellerId = getSellerId(authentication);

        service.delete(productId, sellerId, attributeId);
    }

    private UUID getSellerId(Authentication authentication) {

        // Adapt this to your JWT principal/claims implementation.
        // Do not accept sellerId from the request body.
        Object principal = authentication.getPrincipal();

        if (principal instanceof org.springframework.security.oauth2.jwt.Jwt jwt) {
            String sellerId = jwt.getClaimAsString("seller_id");

            if (sellerId != null) {
                return UUID.fromString(sellerId);
            }
        }

        throw new IllegalStateException(
            "Seller ID is missing from authenticated JWT"
        );
    }
}
