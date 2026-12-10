
package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CreateProductAttributeRequest;
import com.slicko.catalog.dto.response.ProductAttributeResponse;
import com.slicko.catalog.service.ProductAttributeService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/product-attributes")
public class ProductAttributeController {

    private final ProductAttributeService attributeService;

    public ProductAttributeController(
        ProductAttributeService attributeService
    ) {
        this.attributeService = attributeService;
    }

    // Create attribute
    @PostMapping
    public ResponseEntity<ProductAttributeResponse> create(
        @Valid @RequestBody CreateProductAttributeRequest request
    ) {

        ProductAttributeResponse response =
            attributeService.create(request);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    // Get all attributes
    @GetMapping
    public ResponseEntity<List<ProductAttributeResponse>> list() {

        return ResponseEntity.ok(
            attributeService.list()
        );
    }

    // Get attributes by category
    @GetMapping("/category/{categoryId}")
    public ResponseEntity<List<ProductAttributeResponse>> listByCategory(
        @PathVariable UUID categoryId
    ) {

        return ResponseEntity.ok(
            attributeService.listByCategory(categoryId)
        );
    }

    // Get attribute by code
    @GetMapping("/code/{code}")
    public ResponseEntity<ProductAttributeResponse> getByCode(
        @PathVariable String code
    ) {

        return ResponseEntity.ok(
            attributeService.getByCode(code)
        );
    }

    // Get attribute by UUID
    @GetMapping("/{attributeId}")
    public ResponseEntity<ProductAttributeResponse> get(
        @PathVariable UUID attributeId
    ) {

        return ResponseEntity.ok(
            attributeService.get(attributeId)
        );
    }

    // Update attribute
    @PutMapping("/{attributeId}")
    public ResponseEntity<ProductAttributeResponse> update(
        @PathVariable UUID attributeId,
        @Valid @RequestBody CreateProductAttributeRequest request
    ) {

        return ResponseEntity.ok(
            attributeService.update(attributeId, request)
        );
    }
}
