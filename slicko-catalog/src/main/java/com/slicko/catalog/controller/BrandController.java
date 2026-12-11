package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CreateBrandRequest;
import com.slicko.catalog.dto.response.BrandResponse;
import com.slicko.catalog.service.BrandService;
import com.slicko.common.error.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class BrandController {

    private final BrandService service;

    public BrandController(BrandService service) {
        this.service = service;
    }

    @GetMapping("/brands")
    public ApiResponse<List<BrandResponse>> list() {
        return ApiResponse.of(service.list());
    }

    @GetMapping("/brands/{brandId}")
    public ApiResponse<BrandResponse> get(@PathVariable UUID brandId) {
        return ApiResponse.of(service.get(brandId));
    }

    @PostMapping("/admin/brands")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<BrandResponse> create(@Valid @RequestBody CreateBrandRequest request) {
        return ApiResponse.of(service.create(request));
    }

    @PutMapping("/admin/brands/{brandId}")
    public ApiResponse<BrandResponse> update(@PathVariable UUID brandId,
                                            @Valid @RequestBody CreateBrandRequest request) {
        return ApiResponse.of(service.update(brandId, request));
    }
}
