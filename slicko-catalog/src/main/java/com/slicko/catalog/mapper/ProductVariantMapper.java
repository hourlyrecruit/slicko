
package com.slicko.catalog.mapper;

import com.slicko.catalog.dto.response.ProductVariantResponse;
import com.slicko.catalog.entity.ProductVariant;

public final class ProductVariantMapper {

    private ProductVariantMapper() {
        // Utility class
    }

    public static ProductVariantResponse toResponse(ProductVariant variant) {

        if (variant == null) {
            return null;
        }

        return new ProductVariantResponse(
            variant.getPublicId(),
            variant.getProduct().getPublicId(),
            variant.getSku(),
            variant.getVariantName(),
            variant.getPricePaise(),
            variant.getMrpPaise(),
            variant.getCurrency(),
            variant.getStatus(),
            variant.isDefaultVariant(),
            variant.getCreatedAt(),
            variant.getUpdatedAt()
        );
    }
}
