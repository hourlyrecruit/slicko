
package com.slicko.catalog.mapper;

import com.slicko.catalog.dto.response.CategoryResponse;
import com.slicko.catalog.entity.Category;

public final class CategoryMapper {

    private CategoryMapper() {
        // Utility class
    }

    public static CategoryResponse toResponse(Category category) {

        if (category == null) {
            return null;
        }

        return new CategoryResponse(
            category.getPublicId(),
            category.getName(),
            category.getSlug(),
            category.getDescription(),
            category.getParent() == null
                ? null
                : category.getParent().getPublicId(),
            category.getDepth(),
            category.isActive()
        );
    }
}
