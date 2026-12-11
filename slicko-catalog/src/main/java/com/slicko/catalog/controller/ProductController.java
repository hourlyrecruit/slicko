package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.*;
import com.slicko.catalog.dto.response.ProductDetailResponse;
import com.slicko.catalog.dto.response.ProductResponse;
import com.slicko.catalog.dto.response.ProductSummaryResponse;
import com.slicko.catalog.service.ProductService;
import com.slicko.common.error.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Validated
public class ProductController {
    private final ProductService s;

    public ProductController(ProductService s) {
        this.s = s;
    }

    @GetMapping("/products")
    public ApiResponse<Page<ProductSummaryResponse>> browse(
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) UUID sellerId,
            @RequestParam(required = false) Long minPricePaise,
            @RequestParam(required = false) Long maxPricePaise,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.of(s.browse(categoryId, brandId, sellerId, minPricePaise, maxPricePaise, q, sort, page, size));
    }

    @GetMapping("/products/{id}")
    public ApiResponse<ProductDetailResponse> getDetail(@PathVariable UUID id) {
        return ApiResponse.of(s.getDetail(id));
    }

    @GetMapping("/products/slug/{slug}")
    public ApiResponse<ProductDetailResponse> getDetailBySlug(@PathVariable String slug) {
        return ApiResponse.of(s.getDetailBySlug(slug));
    }

    @GetMapping("/products/search")
    public ApiResponse<Page<ProductResponse>> search(
            @RequestParam @Size(min = 2, max = 100) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.of(s.search(q, page, size));
    }

    @PostMapping("/seller/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ProductResponse> create(@Valid @RequestBody CreateProductRequest r) {
        return ApiResponse.of(s.create(r));
    }

    @PutMapping("/seller/products/{id}")
    public ApiResponse<ProductResponse> update(@PathVariable UUID id, @Valid @RequestBody UpdateProductRequest r) {
        return ApiResponse.of(s.update(id, r));
    }

    @GetMapping("/seller/products/{id}")
    public ApiResponse<ProductResponse> getOwn(@PathVariable UUID id) {
        return ApiResponse.of(s.getOwn(id));
    }

    @DeleteMapping("/seller/products/{id}")
    public ApiResponse<Void> deactivate(@PathVariable UUID id) {
        s.deactivate(id);
        return ApiResponse.of(null);
    }

    @PostMapping("/seller/products/{id}/submit")
    public ApiResponse<Void> submit(@PathVariable UUID id) {
        s.submit(id);
        return ApiResponse.of(null);
    }

    @GetMapping("/seller/products")
    public ApiResponse<Page<ProductResponse>> sellerProducts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.of(s.myProducts(page, size));
    }
}
