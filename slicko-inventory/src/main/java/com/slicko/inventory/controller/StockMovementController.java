
package com.slicko.inventory.controller;

import com.slicko.inventory.dto.response.StockMovementResponse;
import com.slicko.inventory.entity.StockMovement;
import com.slicko.inventory.repository.StockMovementRepository;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/movements")
@Validated
public class StockMovementController {

    private final StockMovementRepository movementRepository;

    public StockMovementController(
        StockMovementRepository movementRepository) {
        this.movementRepository = movementRepository;
    }

    // Get movement history by inventory ID
    @GetMapping("/inventory/{inventoryId}")
    @Transactional(readOnly = true)
    public ResponseEntity<List<StockMovementResponse>> getMovementsByInventory(
        @PathVariable @Min(1) Long inventoryId) {

        List<StockMovementResponse> response =
            movementRepository
                .findByInventoryIdOrderByCreatedAtDesc(inventoryId)
                .stream()
                .map(this::mapToResponse)
                .toList();

        return ResponseEntity.ok(response);
    }

    // Get movement history by reference ID
    @GetMapping("/reference/{referenceId}")
    @Transactional(readOnly = true)
    public ResponseEntity<List<StockMovementResponse>> getMovementsByReference(
        @PathVariable @NotBlank String referenceId) {

        List<StockMovementResponse> response =
            movementRepository.findByReferenceId(referenceId)
                .stream()
                .map(this::mapToResponse)
                .toList();

        return ResponseEntity.ok(response);
    }

    // Convert entity into response DTO
    private StockMovementResponse mapToResponse(StockMovement movement) {

        return new StockMovementResponse(
            movement.getId(),
            movement.getInventory().getId(),
            movement.getInventory().getProductId(),
            movement.getInventory().getSellerId(),
            movement.getInventory().getSku(),
            movement.getMovementType(),
            movement.getQuantity(),
            movement.getReferenceId(),
            movement.getReasonCode(),
            movement.getDescription(),
            movement.getCreatedBy(),
            movement.getCreatedAt()
        );
    }
}
