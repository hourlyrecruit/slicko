
package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.CreateProductImageRequest;
import com.slicko.catalog.dto.response.ProductImageResponse;

import java.util.List;
import java.util.UUID;

public interface ImageService {

    ProductImageResponse addImage(
        UUID productId,
        UUID sellerId,
        CreateProductImageRequest request
    );

    List<ProductImageResponse> getProductImages(
        UUID productId,
        UUID sellerId
    );

    ProductImageResponse setPrimaryImage(
        UUID productId,
        UUID imageId,
        UUID sellerId
    );

    void deleteImage(
        UUID productId,
        UUID imageId,
        UUID sellerId
    );

    void reorderImages(
        UUID productId,
        UUID sellerId,
        java.util.List<java.util.UUID> orderedImageIds
    );
}
