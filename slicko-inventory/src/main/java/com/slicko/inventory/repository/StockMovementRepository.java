package com.slicko.inventory.repository;

import com.slicko.inventory.entity.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository
    extends JpaRepository<StockMovement, Long> {

    List<StockMovement> findByInventoryIdOrderByCreatedAtDesc(
        Long inventoryId
    );

    List<StockMovement> findByReferenceId(String referenceId);
}
