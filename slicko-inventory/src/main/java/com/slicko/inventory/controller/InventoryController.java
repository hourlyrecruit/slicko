
package com.slicko.inventory.controller;

import com.slicko.inventory.dto.request.CreateStockRequest;
import com.slicko.inventory.dto.response.AvailabilityResponse;
import com.slicko.inventory.dto.response.StockResponse;
import com.slicko.inventory.service.AvailabilityService;
import com.slicko.inventory.service.StockService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory")
@Validated
public class InventoryController {

    private final StockService stockService;
    private final AvailabilityService availabilityService;

    public InventoryController(
        StockService stockService,
        AvailabilityService availabilityService) {
        this.stockService = stockService;
        this.availabilityService = availabilityService;
    }

    // Create initial stock for a product
    @PostMapping
    public ResponseEntity<StockResponse> createStock(
        @Valid @RequestBody CreateStockRequest request) {

        StockResponse response = stockService.createStock(request);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    // Get inventory by inventory ID
    @GetMapping("/{inventoryId}")
    public ResponseEntity<StockResponse> getStock(
        @PathVariable
        @NotNull
        @Min(1) Long inventoryId) {

        StockResponse response = stockService.getStock(inventoryId);

        return ResponseEntity.ok(response);
    }

    // Get inventory by product ID and seller ID
    @GetMapping("/product/{productId}/seller/{sellerId}")
    public ResponseEntity<StockResponse> getStockByProductAndSeller(
        @PathVariable @Min(1) Long productId,
        @PathVariable @Min(1) Long sellerId) {

        StockResponse response =
            stockService.getStockByProductAndSeller(productId, sellerId);

        return ResponseEntity.ok(response);
    }

    // Check available stock
    @GetMapping("/availability")
    public ResponseEntity<AvailabilityResponse> checkAvailability(
        @RequestParam @Min(1) Long productId,
        @RequestParam @Min(1) Long sellerId,
        @RequestParam @Min(1) Integer quantity) {

        AvailabilityResponse response =
            availabilityService.checkAvailability(
                productId,
                sellerId,
                quantity
            );

        return ResponseEntity.ok(response);
    }
}
