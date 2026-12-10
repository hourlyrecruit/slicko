package com.slicko.catalog.controller;

import com.slicko.catalog.dto.response.ProductResponse;
import com.slicko.catalog.service.ProductModerationService;
import com.slicko.common.error.ApiResponse;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ProductModerationController {

    private final ProductModerationService service;

    public ProductModerationController(ProductModerationService service) {
        this.service = service;
    }

    @GetMapping("/admin/products")
    public ApiResponse<Page<ProductResponse>> queue(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.of(service.queue(page, size));
    }

    @PostMapping("/admin/products/{productId}/approve")
    public ApiResponse<ProductResponse> approve(@PathVariable UUID productId,
                                                @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.of(service.approve(productId, body == null ? null : body.get("note")));
    }

    @PostMapping("/admin/products/{productId}/reject")
    public ApiResponse<ProductResponse> reject(@PathVariable UUID productId,
                                              @RequestBody Map<String, String> body) {
        return ApiResponse.of(service.reject(productId, body.get("reasonCode"), body.get("reason")));
    }

    @PostMapping("/admin/products/{productId}/deactivate")
    public ApiResponse<ProductResponse> deactivate(@PathVariable UUID productId,
                                                  @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.of(service.deactivate(productId, body == null ? null : body.get("reason")));
    }
}
