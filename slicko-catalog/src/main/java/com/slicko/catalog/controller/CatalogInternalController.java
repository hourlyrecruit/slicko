package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.CheckoutValidationRequest;
import com.slicko.catalog.dto.response.CheckoutValidationResponse;
import com.slicko.catalog.dto.response.VariantLookupResponse;
import com.slicko.catalog.service.CatalogInternalService;
import com.slicko.common.error.ApiResponse;
import jakarta.validation.Valid;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/products")
public class CatalogInternalController {

    private final CatalogInternalService service;

    public CatalogInternalController(CatalogInternalService service) {
        this.service = service;
    }

    @PostMapping("/checkout-validation")
    public ApiResponse<CheckoutValidationResponse> checkoutValidation(
            @Valid @RequestBody CheckoutValidationRequest request) {
        return ApiResponse.of(service.checkoutValidation(request));
    }

    @GetMapping("/variants")
    public ApiResponse<List<VariantLookupResponse>> variants(
            @RequestParam("skus") String skus) {
        List<String> list = Arrays.stream(skus.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
        return ApiResponse.of(service.variantLookup(list));
    }

    @GetMapping("/variants/{sku}")
    public ApiResponse<VariantLookupResponse> variantBySku(@PathVariable String sku) {
        return ApiResponse.of(service.variantBySku(sku));
    }
}
