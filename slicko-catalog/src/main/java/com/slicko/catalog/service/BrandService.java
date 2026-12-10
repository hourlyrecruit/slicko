
package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.CreateBrandRequest;
import com.slicko.catalog.dto.response.BrandResponse;

import java.util.List;
import java.util.UUID;

/**
 * Service interface for managing brands in SLICKO Catalog Service.
 */
public interface BrandService {

    /**
     * Create a new brand.
     */
    BrandResponse create(CreateBrandRequest request);

    /**
     * Retrieve all brands.
     */
    List<BrandResponse> list();

    /**
     * Retrieve a brand using its public UUID.
     */
    BrandResponse get(UUID brandId);

    /**
     * Update an existing brand.
     */
    BrandResponse update(UUID brandId, CreateBrandRequest request);

    /**
     * Soft-deactivate a brand.
     */
    void deactivate(UUID brandId);
}
