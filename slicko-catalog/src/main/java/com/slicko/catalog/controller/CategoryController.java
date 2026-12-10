
package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CreateCategoryRequest;
import com.slicko.catalog.dto.response.CategoryResponse;
import com.slicko.catalog.service.CategoryService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    /**
     * Create a new category.
     */
    @PostMapping
    public ResponseEntity<CategoryResponse> create(
        @Valid @RequestBody CreateCategoryRequest request) {

        CategoryResponse response = categoryService.create(request);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    /**
     * Retrieve all active categories.
     */
    @GetMapping
    public ResponseEntity<List<CategoryResponse>> list() {

        List<CategoryResponse> categories = categoryService.list();

        return ResponseEntity.ok(categories);
    }

    /**
     * Retrieve a category by its public UUID.
     */
    @GetMapping("/{categoryId}")
    public ResponseEntity<CategoryResponse> get(
        @PathVariable UUID categoryId) {

        CategoryResponse response = categoryService.get(categoryId);

        return ResponseEntity.ok(response);
    }

    /**
     * Update an existing category.
     */
    @PutMapping("/{categoryId}")
    public ResponseEntity<CategoryResponse> update(
        @PathVariable UUID categoryId,
        @Valid @RequestBody CreateCategoryRequest request) {

        CategoryResponse response =
            categoryService.update(categoryId, request);

        return ResponseEntity.ok(response);
    }

    /**
     * Deactivate a category.
     */
    @DeleteMapping("/{categoryId}")
    public ResponseEntity<Void> deactivate(
        @PathVariable UUID categoryId) {

        categoryService.deactivate(categoryId);

        return ResponseEntity.noContent().build();
    }
}
