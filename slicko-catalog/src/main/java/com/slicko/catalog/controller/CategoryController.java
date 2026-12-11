package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CreateCategoryRequest;
import com.slicko.catalog.dto.response.CategoryResponse;
import com.slicko.catalog.service.CategoryService;
import com.slicko.common.error.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class CategoryController {

    private final CategoryService service;

    public CategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping("/categories")
    public ApiResponse<List<CategoryResponse>> list() {
        return ApiResponse.of(service.list());
    }

    @GetMapping("/categories/{categoryId}")
    public ApiResponse<CategoryResponse> get(@PathVariable UUID categoryId) {
        return ApiResponse.of(service.get(categoryId));
    }

    @PostMapping("/admin/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CategoryResponse> create(@Valid @RequestBody CreateCategoryRequest request) {
        return ApiResponse.of(service.create(request));
    }

    @PutMapping("/admin/categories/{categoryId}")
    public ApiResponse<CategoryResponse> update(@PathVariable UUID categoryId,
                                               @Valid @RequestBody CreateCategoryRequest request) {
        return ApiResponse.of(service.update(categoryId, request));
    }
}
