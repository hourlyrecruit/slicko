package com.slicko.catalog.controller;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/productimage")
public class ProductImageController {
    @GetMapping("/health")
    public String status() {
        return "ProductImage module scaffold ready";
    }
}
