package com.slicko.catalog.controller;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/productmoderation")
public class ProductModerationController {
    @GetMapping("/health")
    public String status() {
        return "ProductModeration module scaffold ready";
    }
}
