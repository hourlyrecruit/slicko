package com.slicko.cart.service;

import com.slicko.cart.dto.request.AddItemRequest;
import com.slicko.cart.dto.request.UpdateQuantityRequest;
import com.slicko.cart.dto.response.CartResponse;
import com.slicko.cart.dto.response.CartValidationResponse;

import java.util.UUID;

public interface CartService {

    // Retrieve customer's active cart
    CartResponse getCart(UUID customerAuthUserId);

    // Add a new SKU or merge existing SKU quantity
    CartResponse addItem(
        UUID customerAuthUserId,
        AddItemRequest request
    );

    // Update cart item quantity
    CartResponse updateQuantity(
        UUID customerAuthUserId,
        String sku,
        UpdateQuantityRequest request
    );

    // Remove a particular SKU
    void removeItem(
        UUID customerAuthUserId,
        String sku
    );

    // Clear all cart items
    void clearCart(UUID customerAuthUserId);

    // Validate cart products, prices and inventory
    CartValidationResponse validateCart(
        UUID customerAuthUserId
    );
}
