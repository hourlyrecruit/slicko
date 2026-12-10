
package com.slicko.inventory.service;

import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.entity.StockMovement;
import com.slicko.inventory.enums.AdjustmentReasonCode;
import com.slicko.inventory.enums.MovementType;
import com.slicko.inventory.repository.StockMovementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MovementLedger {

    private final StockMovementRepository movementRepository;

    public MovementLedger(StockMovementRepository movementRepository) {
        this.movementRepository = movementRepository;
    }

    @Transactional
    public StockMovement record(
        Inventory inventory,
        MovementType movementType,
        Integer quantity,
        String referenceId,
        AdjustmentReasonCode reasonCode,
        String description,
        Long createdBy) {

        StockMovement movement = new StockMovement();

        movement.setInventory(inventory);
        movement.setMovementType(movementType);
        movement.setQuantity(quantity);
        movement.setReferenceId(referenceId);
        movement.setReasonCode(reasonCode);
        movement.setDescription(description);
        movement.setCreatedBy(createdBy);

        return movementRepository.save(movement);
    }
}
