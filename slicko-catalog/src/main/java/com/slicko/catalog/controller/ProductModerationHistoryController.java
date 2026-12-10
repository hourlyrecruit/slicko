
package com.slicko.catalog.controller;

import com.slicko.catalog.dto.response.ProductModerationHistoryResponse;
import com.slicko.catalog.service.ProductModerationHistoryService;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/products")
public class ProductModerationHistoryController {

    private final ProductModerationHistoryService historyService;

    public ProductModerationHistoryController(
        ProductModerationHistoryService historyService) {
        this.historyService = historyService;
    }

    @GetMapping("/{productId}/moderation-history")
    public List<ProductModerationHistoryResponse> getProductHistory(
        @PathVariable UUID productId) {

        return historyService.getByProduct(productId);
    }
}
