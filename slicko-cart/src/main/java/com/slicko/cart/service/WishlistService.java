package com.slicko.cart.service;

import com.slicko.cart.dto.request.WishlistItemRequest;
import com.slicko.cart.dto.response.WishlistResponse;

import java.util.UUID;

public interface WishlistService {

    // Get customer's wishlist.
    WishlistResponse getWishlist(UUID customerAuthUserId);

    // Add an item to wishlist.
    WishlistResponse addItem(
        UUID customerAuthUserId,
        WishlistItemRequest request
    );

    // Remove a specific item from wishlist.
    void removeItem(
        UUID customerAuthUserId,
        String sku
    );

    // Clear customer's entire wishlist.
    void clearWishlist(UUID customerAuthUserId);
}
