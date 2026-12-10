package com.slicko.cart.repository;

import com.slicko.cart.entity.WishlistItem;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WishlistRepository
    extends JpaRepository<WishlistItem, Long> {

    // Get all wishlist items for a customer.
    List<WishlistItem> findAllByCustomerAuthUserIdOrderByCreatedAtDesc(
        UUID customerAuthUserId
    );

    // Find a specific SKU in a customer's wishlist.
    Optional<WishlistItem> findByCustomerAuthUserIdAndSku(
        UUID customerAuthUserId,
        String sku
    );

    // Check whether a SKU already exists.
    boolean existsByCustomerAuthUserIdAndSku(
        UUID customerAuthUserId,
        String sku
    );

    // Count customer's wishlist items.
    long countByCustomerAuthUserId(UUID customerAuthUserId);

    // Remove a specific SKU from a customer's wishlist.
    void deleteByCustomerAuthUserIdAndSku(
        UUID customerAuthUserId,
        String sku
    );

    // Remove all wishlist items belonging to a customer.
    void deleteAllByCustomerAuthUserId(UUID customerAuthUserId);
}
