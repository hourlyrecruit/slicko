package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.*;
import com.slicko.catalog.dto.response.*;

import java.util.*;

import org.springframework.data.domain.Page;

public interface ProductService {
    ProductResponse create(CreateProductRequest r);

    ProductResponse update(UUID id, UpdateProductRequest r);

    ProductResponse get(UUID id);

    ProductResponse getOwn(UUID id);

    ProductResponse getBySlug(String slug);

    com.slicko.catalog.dto.response.ProductDetailResponse getDetail(UUID id);

    com.slicko.catalog.dto.response.ProductDetailResponse getDetailBySlug(String slug);

    org.springframework.data.domain.Page<ProductSummaryResponse> browse(
            java.util.UUID categoryId, java.util.UUID brandId, java.util.UUID sellerId,
            Long minPricePaise, Long maxPricePaise, String q, String sort,
            int page, int size);

    Page<ProductResponse> search(String q, int page, int size);

    Page<ProductResponse> sellerProducts(UUID sellerId, int page, int size);

    Page<ProductResponse> myProducts(int page, int size);

    void submit(UUID id);

    void deactivate(UUID id);
}
