
package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.CreateProductVariantRequest;
import com.slicko.catalog.dto.request.UpdateProductVariantRequest;
import com.slicko.catalog.dto.response.ProductVariantResponse;

import java.util.List;
import java.util.UUID;

public interface ProductVariantService {

    ProductVariantResponse create(
        UUID productId,
        UUID sellerId,
        CreateProductVariantRequest request
    );

    List<ProductVariantResponse> getByProduct(
        UUID productId,
        UUID sellerId
    );

    ProductVariantResponse getById(
        UUID productId,
        UUID variantId,
        UUID sellerId
    );

    ProductVariantResponse update(
        UUID productId,
        UUID variantId,
        UUID sellerId,
        UpdateProductVariantRequest request
    );

    ProductVariantResponse setDefault(
        UUID productId,
        UUID variantId,
        UUID sellerId
    );

    void deactivate(
        UUID productId,
        UUID variantId,
        UUID sellerId
    );
}
