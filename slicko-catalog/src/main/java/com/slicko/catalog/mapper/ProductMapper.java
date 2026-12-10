
package com.slicko.catalog.mapper;

import com.slicko.catalog.dto.response.ProductResponse;
import com.slicko.catalog.entity.Product;

public final class ProductMapper {

    private ProductMapper() {
        // Utility class
    }

    public static ProductResponse toResponse(Product product) {

        if (product == null) {
            return null;
        }

        return new ProductResponse(
            product.getPublicId(),
            product.getSellerId(),
            product.getName(),
            product.getSlug(),
            product.getDescription(),
            product.getStatus(),
            product.getCategory() == null
                ? null
                : product.getCategory().getPublicId(),
            product.getBrand() == null
                ? null
                : product.getBrand().getPublicId(),
            product.getMinPricePaise(),
            product.getMaxPricePaise()
        );
    }
}
