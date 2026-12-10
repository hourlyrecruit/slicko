
package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CreateBrandRequest;
import com.slicko.catalog.dto.response.BrandResponse;
import com.slicko.catalog.service.BrandService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/brands")
public class BrandController {

    private final BrandService brandService;

    public BrandController(BrandService brandService) {
        this.brandService = brandService;
    }

    /**
     * Create a new brand.
     */
    @PostMapping
    public ResponseEntity<BrandResponse> create(
        @Valid @RequestBody CreateBrandRequest request) {

        BrandResponse response = brandService.create(request);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    /**
     * Get all active brands.
     */
    @GetMapping
    public ResponseEntity<List<BrandResponse>> list() {

        List<BrandResponse> response = brandService.list();

        return ResponseEntity.ok(response);
    }

    /**
     * Get brand by public UUID.
     */
    @GetMapping("/{brandId}")
    public ResponseEntity<BrandResponse> get(
        @PathVariable UUID brandId) {

        BrandResponse response = brandService.get(brandId);

        return ResponseEntity.ok(response);
    }

    /**
     * Update an existing brand.
     */
    @PutMapping("/{brandId}")
    public ResponseEntity<BrandResponse> update(
        @PathVariable UUID brandId,
        @Valid @RequestBody CreateBrandRequest request) {

        BrandResponse response =
            brandService.update(brandId, request);

        return ResponseEntity.ok(response);
    }

    /**
     * Soft-deactivate a brand.
     */
    @DeleteMapping("/{brandId}")
    public ResponseEntity<Void> deactivate(
        @PathVariable UUID brandId) {

        brandService.deactivate(brandId);

        return ResponseEntity.noContent().build();
    }
}
