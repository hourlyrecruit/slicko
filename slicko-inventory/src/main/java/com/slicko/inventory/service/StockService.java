
package com.slicko.inventory.service;

import com.slicko.inventory.dto.request.AdjustStockRequest;
import com.slicko.inventory.dto.request.CreateStockRequest;
import com.slicko.inventory.dto.response.StockResponse;
import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.enums.MovementType;
import com.slicko.inventory.exception.DuplicateStockException;
import com.slicko.inventory.exception.InsufficientStockException;
import com.slicko.inventory.exception.StockNotFoundException;
import com.slicko.inventory.repository.InventoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class StockService {

    private final InventoryRepository inventoryRepository;
    private final MovementLedger movementLedger;
    private final LowStockNotifier lowStockNotifier;

    public StockService(
        InventoryRepository inventoryRepository,
        MovementLedger movementLedger,
        LowStockNotifier lowStockNotifier) {

        this.inventoryRepository = inventoryRepository;
        this.movementLedger = movementLedger;
        this.lowStockNotifier = lowStockNotifier;
    }

    @Transactional
    public StockResponse createStock(CreateStockRequest request) {

        if (inventoryRepository.existsBySellerIdAndSku(
            request.sellerId(), request.sku())) {

            throw new DuplicateStockException(
                "Inventory already exists for seller ID: " + request.sellerId()
                    + " and SKU: " + request.sku());
        }

        if (inventoryRepository.findBySku(request.sku()).isPresent()) {
            throw new DuplicateStockException(
                "SKU already exists: " + request.sku());
        }

        Inventory inventory = new Inventory();

        inventory.setProductId(request.productId());
        inventory.setSellerId(request.sellerId());
        inventory.setSku(request.sku());
        inventory.setTotalQuantity(request.initialQuantity());
        inventory.setReservedQuantity(0);
        inventory.setAvailableQuantity(request.initialQuantity());
        inventory.setLowStockThreshold(request.lowStockThreshold());
        inventory.setActive(true);

        Inventory savedInventory =
            inventoryRepository.save(inventory);

        if (request.initialQuantity() > 0) {
            movementLedger.record(
                savedInventory,
                MovementType.STOCK_IN,
                request.initialQuantity(),
                "INITIAL-" + savedInventory.getId(),
                null,
                "Initial inventory created",
                null
            );
        }

        lowStockNotifier.checkAndNotify(savedInventory);

        return toStockResponse(savedInventory);
    }

    @Transactional
    public StockResponse adjustStock(AdjustStockRequest request) {

        Inventory inventory = inventoryRepository
            .findByIdForUpdate(request.inventoryId())
            .orElseThrow(() ->
                new StockNotFoundException(request.inventoryId()));

        MovementType movementType = request.movementType();

        if (movementType != MovementType.ADJUSTMENT_IN
            && movementType != MovementType.ADJUSTMENT_OUT) {
            throw new IllegalArgumentException(
                "Only ADJUSTMENT_IN and ADJUSTMENT_OUT are allowed");
        }

        int quantity = request.quantity();

        if (movementType == MovementType.ADJUSTMENT_IN) {

            inventory.setTotalQuantity(
                inventory.getTotalQuantity() + quantity);

            inventory.setAvailableQuantity(
                inventory.getAvailableQuantity() + quantity);

        } else {

            if (inventory.getAvailableQuantity() < quantity) {
                throw new InsufficientStockException(
                    inventory.getSku(),
                    quantity,
                    inventory.getAvailableQuantity());
            }

            inventory.setTotalQuantity(
                inventory.getTotalQuantity() - quantity);

            inventory.setAvailableQuantity(
                inventory.getAvailableQuantity() - quantity);
        }

        Inventory savedInventory =
            inventoryRepository.save(inventory);

        movementLedger.record(
            savedInventory,
            movementType,
            quantity,
            "ADJUSTMENT-" + savedInventory.getId()
                + "-" + System.nanoTime(),
            request.reasonCode(),
            request.description(),
            null
        );

        lowStockNotifier.checkAndNotify(savedInventory);

        return toStockResponse(savedInventory);
    }

    @Transactional(readOnly = true)
    public StockResponse getStock(Long inventoryId) {

        Inventory inventory = inventoryRepository.findById(inventoryId)
            .orElseThrow(() ->
                new StockNotFoundException(inventoryId));

        return toStockResponse(inventory);
    }

    @Transactional(readOnly = true)
    public StockResponse getStockByProductAndSeller(
        UUID productId, UUID sellerId) {

        Inventory inventory = inventoryRepository
            .findByProductIdAndSellerId(productId, sellerId)
            .orElseThrow(() ->
                new StockNotFoundException(productId, sellerId));

        return toStockResponse(inventory);
    }

    private StockResponse toStockResponse(Inventory inventory) {

        boolean lowStock = inventory.getAvailableQuantity()
            <= inventory.getLowStockThreshold();

        return new StockResponse(
            inventory.getId(),
            inventory.getProductId(),
            inventory.getSellerId(),
            inventory.getSku(),
            inventory.getTotalQuantity(),
            inventory.getReservedQuantity(),
            inventory.getAvailableQuantity(),
            inventory.getLowStockThreshold(),
            lowStock,
            inventory.getActive(),
            inventory.getCreatedAt(),
            inventory.getUpdatedAt()
        );
    }
}
