package com.slicko.cart.controller;

import com.slicko.cart.dto.request.WishlistItemRequest;
import com.slicko.cart.dto.response.WishlistResponse;
import com.slicko.cart.service.WishlistService;
import com.slicko.common.error.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/wishlist")
@Tag(
    name = "Wishlist Management",
    description = "APIs for managing customer wishlist items"
)
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    // GET CUSTOMER WISHLIST

    @GetMapping
    @Operation(
        summary = "Get customer wishlist",
        description = "Retrieves all wishlist items belonging to the authenticated customer."
    )
    public ResponseEntity<ApiResponse<WishlistResponse>> getWishlist(
        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt) {

        UUID customerAuthUserId = getCustomerId(jwt);

        WishlistResponse response =
            wishlistService.getWishlist(customerAuthUserId);

        return ResponseEntity.ok(ApiResponse.of(response));
    }

    // ADD ITEM TO WISHLIST

    @PostMapping("/items")
    @Operation(
        summary = "Add item to wishlist",
        description = "Adds a product to the authenticated customer's wishlist using its SKU."
    )
    public ResponseEntity<ApiResponse<WishlistResponse>> addItem(
        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt,
        @RequestBody WishlistItemRequest request) {

        UUID customerAuthUserId = getCustomerId(jwt);

        WishlistResponse response =
            wishlistService.addItem(customerAuthUserId, request);

        return ResponseEntity.ok(ApiResponse.of(response));
    }

    // REMOVE ITEM FROM WISHLIST

    @DeleteMapping("/items/{sku}")
    @Operation(
        summary = "Remove wishlist item",
        description = "Removes a specific SKU from the authenticated customer's wishlist."
    )
    public ResponseEntity<Void> removeItem(
        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable String sku) {

        UUID customerAuthUserId = getCustomerId(jwt);

        wishlistService.removeItem(customerAuthUserId, sku);

        return ResponseEntity.noContent().build();
    }

    // CLEAR CUSTOMER WISHLIST

    @DeleteMapping
    @Operation(
        summary = "Clear customer wishlist",
        description = "Removes all items from the authenticated customer's wishlist."
    )
    public ResponseEntity<Void> clearWishlist(
        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt) {

        UUID customerAuthUserId = getCustomerId(jwt);

        wishlistService.clearWishlist(customerAuthUserId);

        return ResponseEntity.noContent().build();
    }

    // EXTRACT CUSTOMER ID FROM JWT

    private UUID getCustomerId(Jwt jwt) {

        if (jwt == null || jwt.getSubject() == null) {
            throw new AccessDeniedException(
                "Authenticated customer information is missing"
            );
        }

        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new AccessDeniedException(
                "Invalid customer ID in authentication token"
            );
        }
    }
}
