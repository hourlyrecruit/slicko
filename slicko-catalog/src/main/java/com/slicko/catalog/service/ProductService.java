package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.*;
import com.slicko.catalog.dto.response.*;

import java.util.*;

import org.springframework.data.domain.Page;

public interface ProductService {
    ProductResponse create(CreateProductRequest r);

    ProductResponse update(UUID id, UpdateProductRequest r);

    ProductResponse get(UUID id);

    Page<ProductResponse> browse(int page, int size, String search);

    Page<ProductResponse> sellerProducts(UUID sellerId, int page, int size);

    void submit(UUID id);
}
