
package com.slicko.inventory.controller;

import com.slicko.inventory.dto.request.AdjustStockRequest;
import com.slicko.inventory.dto.response.StockResponse;
import com.slicko.inventory.service.StockService;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory/adjustments")
public class StockAdjustmentController {

    private final StockService stockService;

    public StockAdjustmentController(StockService stockService) {
        this.stockService = stockService;
    }

    // Add or reduce stock
    @PostMapping
    public ResponseEntity<StockResponse> adjustStock(
        @Valid @RequestBody AdjustStockRequest request) {

        StockResponse response = stockService.adjustStock(request);

        return ResponseEntity.ok(response);
    }
}
