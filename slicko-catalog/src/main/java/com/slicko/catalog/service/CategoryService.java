
package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.CreateCategoryRequest;
import com.slicko.catalog.dto.response.CategoryResponse;

import java.util.List;
import java.util.UUID;

/**
 * Service interface for category management.
 *
 * Defines operations for creating, retrieving,
 * updating and deactivating categories.
 */
public interface CategoryService {

    CategoryResponse create(CreateCategoryRequest request);

    List<CategoryResponse> list();

    CategoryResponse get(UUID categoryId);

    CategoryResponse update(UUID categoryId, CreateCategoryRequest request);

    void deactivate(UUID categoryId);
}
