
package com.slicko.catalog.mapper;

import com.slicko.catalog.dto.response.BrandResponse;
import com.slicko.catalog.entity.Brand;

public final class BrandMapper {

    private BrandMapper() {
        // Utility class
    }

    public static BrandResponse toResponse(Brand brand) {

        if (brand == null) {
            return null;
        }

        return new BrandResponse(
            brand.getPublicId(),
            brand.getName(),
            brand.getSlug(),
            brand.getDescription(),
            brand.getLogoKey(),
            brand.isActive()
        );
    }
}
