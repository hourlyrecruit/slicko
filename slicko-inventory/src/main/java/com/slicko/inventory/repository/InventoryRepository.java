
package com.slicko.inventory.repository;

import com.slicko.inventory.entity.Inventory;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InventoryRepository
    extends JpaRepository<Inventory, Long> {

    Optional<Inventory> findByProductIdAndSellerId(
        Long productId,
        Long sellerId
    );

    Optional<Inventory> findBySku(String sku);

    boolean existsByProductIdAndSellerId(
        Long productId,
        Long sellerId
    );

    // Find all inventory records belonging to a seller
    List<Inventory> findAllBySellerId(Long sellerId);

    // Find all inventory records belonging to a product
    List<Inventory> findAllByProductId(Long productId);

    // Lock inventory by ID
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Inventory i WHERE i.id = :id")
    Optional<Inventory> findByIdForUpdate(
        @Param("id") Long id
    );

    // Lock inventory by product and seller
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT i FROM Inventory i
            WHERE i.productId = :productId
            AND i.sellerId = :sellerId
            """)
    Optional<Inventory> findByProductAndSellerForUpdate(
        @Param("productId") Long productId,
        @Param("sellerId") Long sellerId
    );
}
