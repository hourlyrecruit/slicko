package com.slicko.cart.controller;

import com.slicko.cart.dto.request.AddItemRequest;
import com.slicko.cart.dto.request.UpdateQuantityRequest;
import com.slicko.cart.dto.response.CartResponse;
import com.slicko.cart.dto.response.CartValidationResponse;
import com.slicko.cart.service.CartService;
import com.slicko.common.error.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cart")
@Tag(
    name = "Cart Management",
    description = "APIs for managing customer shopping carts, including adding products, updating quantities, removing items and clearing carts."
)
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    // =================================================
    // 1. GET CUSTOMER CART
    // =================================================

    @GetMapping
    @Operation(
        summary = "Get customer cart",
        description = "Retrieves the authenticated customer's active shopping cart, including product details, quantities, pricing information, item count and subtotal."
    )
    public ResponseEntity<ApiResponse<CartResponse>> getCart(

        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerAuthUserId = getCustomerId(jwt);

        CartResponse response =
            cartService.getCart(customerAuthUserId);

        return ResponseEntity.ok(
            ApiResponse.of(response)
        );
    }

    // =================================================
    // 2. ADD ITEM TO CART
    // =================================================

    @PostMapping("/items")
    @Operation(
        summary = "Add product to cart",
        description = "Adds a product SKU to the authenticated customer's shopping cart. If the SKU already exists, the requested quantity is merged with the existing quantity. Catalog information is validated before adding the product."
    )
    public ResponseEntity<ApiResponse<CartResponse>> addItem(

        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt,

        @Valid
        @RequestBody
        AddItemRequest request

    ) {

        UUID customerAuthUserId = getCustomerId(jwt);

        CartResponse response =
            cartService.addItem(
                customerAuthUserId,
                request
            );

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(ApiResponse.of(response));
    }

    // =================================================
    // 3. UPDATE CART ITEM QUANTITY
    // =================================================

    @PutMapping("/items/{sku}")
    @Operation(
        summary = "Update cart item quantity",
        description = "Updates the quantity of a specific SKU in the authenticated customer's shopping cart. Quantity must be between 1 and 10. Setting quantity to zero removes the item."
    )
    public ResponseEntity<ApiResponse<CartResponse>> updateQuantity(

        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt,

        @Parameter(
            description = "Unique SKU of the product to update",
            example = "PRIYA-SAREE-INDIGO-01",
            required = true
        )
        @PathVariable
        String sku,

        @Valid
        @RequestBody
        UpdateQuantityRequest request

    ) {

        UUID customerAuthUserId = getCustomerId(jwt);

        CartResponse response =
            cartService.updateQuantity(
                customerAuthUserId,
                sku,
                request
            );

        return ResponseEntity.ok(
            ApiResponse.of(response)
        );
    }

    // =================================================
    // 4. REMOVE ITEM FROM CART
    // =================================================

    @DeleteMapping("/items/{sku}")
    @Operation(
        summary = "Remove item from cart",
        description = "Removes a specific product SKU from the authenticated customer's shopping cart and recalculates the cart subtotal and item count."
    )
    public ResponseEntity<Void> removeItem(

        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt,

        @Parameter(
            description = "Unique SKU of the product to remove",
            example = "PRIYA-SAREE-INDIGO-01",
            required = true
        )
        @PathVariable
        String sku

    ) {

        UUID customerAuthUserId = getCustomerId(jwt);

        cartService.removeItem(
            customerAuthUserId,
            sku
        );

        return ResponseEntity.noContent().build();
    }

    // =================================================
    // 5. CLEAR CUSTOMER CART
    // =================================================

    @DeleteMapping
    @Operation(
        summary = "Clear customer cart",
        description = "Removes all products from the authenticated customer's shopping cart while retaining the cart record."
    )
    public ResponseEntity<Void> clearCart(

        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerAuthUserId = getCustomerId(jwt);

        cartService.clearCart(customerAuthUserId);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/validate")
    @Operation(
        summary = "Validate customer cart",
        description = "Validates cart products, seller eligibility, product prices, and inventory availability before checkout."
    )
    public ResponseEntity<ApiResponse<CartValidationResponse>> validateCart(
        @Parameter(hidden = true)
        @AuthenticationPrincipal Jwt jwt) {

        UUID customerAuthUserId = getCustomerId(jwt);

        CartValidationResponse response =
            cartService.validateCart(customerAuthUserId);

        return ResponseEntity.ok(ApiResponse.of(response));
    }


    // =================================================
    // JWT CUSTOMER IDENTIFICATION
    // =================================================

    private UUID getCustomerId(Jwt jwt) {

        if (jwt == null || jwt.getSubject() == null) {

            throw new AccessDeniedException(
                "Authenticated customer identity is missing"
            );
        }

        try {

            return UUID.fromString(jwt.getSubject());

        } catch (IllegalArgumentException exception) {

            throw new AccessDeniedException(
                "JWT subject must contain a valid customer UUID"
            );
        }
    }
}
