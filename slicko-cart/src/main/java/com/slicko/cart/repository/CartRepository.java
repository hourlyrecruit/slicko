package com.slicko.cart.repository;

import com.slicko.cart.entity.Cart;
import com.slicko.cart.enums.CartStatus;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CartRepository extends JpaRepository<Cart, Long> {

    // Find customer's active cart
    Optional<Cart> findByCustomerAuthUserIdAndStatus(
        UUID customerAuthUserId,
        CartStatus status
    );

    // Find active cart and load its items in the same query
    @EntityGraph(attributePaths = "items")
    Optional<Cart> findWithItemsByCustomerAuthUserIdAndStatus(
        UUID customerAuthUserId,
        CartStatus status
    );

    // Check whether customer already has an active cart
    boolean existsByCustomerAuthUserIdAndStatus(
        UUID customerAuthUserId,
        CartStatus status
    );

    // Find cart using public UUID
    Optional<Cart> findByPublicId(UUID publicId);

}
