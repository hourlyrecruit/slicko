package com.slicko.inventory.repository;

import com.slicko.inventory.entity.Inventory;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryRepository
    extends JpaRepository<Inventory, Long> {

    Optional<Inventory> findByProductIdAndSellerId(
        UUID productId,
        UUID sellerId
    );

    Optional<Inventory> findBySellerIdAndSku(
        UUID sellerId,
        String sku
    );

    Optional<Inventory> findBySku(String sku);

    boolean existsByProductIdAndSellerId(
        UUID productId,
        UUID sellerId
    );

    boolean existsBySellerIdAndSku(
        UUID sellerId,
        String sku
    );

    // Find all inventory records belonging to a seller
    List<Inventory> findAllBySellerId(UUID sellerId);

    // Find all inventory records belonging to a product
    List<Inventory> findAllByProductId(UUID productId);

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
        @Param("productId") UUID productId,
        @Param("sellerId") UUID sellerId
    );

    // Lock inventory by seller and SKU (the reservation contract)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT i FROM Inventory i
            WHERE i.sellerId = :sellerId
            AND i.sku = :sku
            """)
    Optional<Inventory> findBySellerAndSkuForUpdate(
        @Param("sellerId") UUID sellerId,
        @Param("sku") String sku
    );
}
