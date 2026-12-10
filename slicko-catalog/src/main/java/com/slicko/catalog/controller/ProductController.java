package com.slicko.catalog.controller;

import com.slicko.catalog.dto.request.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ProductController {
    private final ProductService s;

    public ProductController(ProductService s) {
        this.s = s;
    }

    @PostMapping("/seller/products")
    public Object create(@Valid @RequestBody CreateProductRequest r) {
        return s.create(r);
    }

    @PutMapping("/seller/products/{id}")
    public Object update(@PathVariable UUID id, @Valid @RequestBody UpdateProductRequest r) {
        return s.update(id, r);
    }

    @GetMapping("/products/{id}")
    public Object get(@PathVariable UUID id) {
        return s.get(id);
    }

    @GetMapping("/products")
    public Object browse(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String search) {
        return s.browse(page, size, search);
    }

    @GetMapping("/seller/{sellerId}/products")
    public Object seller(@PathVariable UUID sellerId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return s.sellerProducts(sellerId, page, size);
    }

    @PostMapping("/seller/products/{id}/submit")
    public void submit(@PathVariable UUID id) {
        s.submit(id);
    }
}
