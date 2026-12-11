
package com.slicko.catalog.controller;

import com.slicko.catalog.client.SellerServiceClient;
import com.slicko.catalog.dto.request.SaveProductAttributeValueRequest;
import com.slicko.catalog.dto.response.ProductAttributeValueResponse;
import com.slicko.catalog.exception.BadRequestException;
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
    private final SellerServiceClient sellerClient;

    public ProductAttributeValueController(
        ProductAttributeValueService service,
        SellerServiceClient sellerClient) {

        this.service = service;
        this.sellerClient = sellerClient;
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

        // The token carries the auth user id, not a seller id. Resolve the
        // seller through the internal eligibility contract, as the product
        // and variant controllers do. This path used to throw
        // IllegalStateException (HTTP 500) for every valid seller token.
        UUID authUserId;
        try {
            authUserId = UUID.fromString(authentication.getName());
        } catch (Exception exception) {
            throw new BadRequestException("Authenticated user must be a seller");
        }

        var envelope = sellerClient.checkSellerEligibilityByUser(authUserId);
        var seller = envelope == null ? null : envelope.data();

        if (seller == null || !seller.eligible() || seller.sellerId() == null) {
            throw new BadRequestException("Seller is not eligible");
        }

        return seller.sellerId();
    }
}
