package com.slicko.cart.repository;

import com.slicko.cart.entity.CartItem;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CartItemRepository
    extends JpaRepository<CartItem, Long> {

    // Find an item using cart ID and SKU
    Optional<CartItem> findByCart_IdAndSku(
        Long cartId,
        String sku
    );

    // Retrieve all items belonging to a cart
    List<CartItem> findAllByCart_IdOrderByAddedAtAsc(
        Long cartId
    );

    // Check whether SKU already exists in a cart
    boolean existsByCart_IdAndSku(
        Long cartId,
        String sku
    );

    // Count total lines in a cart
    long countByCart_Id(Long cartId);

    // Delete a particular SKU from a cart
    long deleteByCart_IdAndSku(
        Long cartId,
        String sku
    );

    // Delete all items belonging to a cart
    long deleteAllByCart_Id(Long cartId);

}
