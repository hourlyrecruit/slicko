package com.slicko.catalog.controller;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/productvariant")
public class ProductVariantController {
    @GetMapping("/health")
    public String status() {
        return "ProductVariant module scaffold ready";
    }
}
