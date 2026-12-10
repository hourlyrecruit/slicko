
package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.request.CreateBrandRequest;
import com.slicko.catalog.dto.response.BrandResponse;
import com.slicko.catalog.entity.Brand;
import com.slicko.catalog.exception.BadRequestException;
import com.slicko.catalog.exception.ResourceNotFoundException;
import com.slicko.catalog.mapper.BrandMapper;
import com.slicko.catalog.repository.BrandRepository;
import com.slicko.catalog.service.BrandService;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class BrandServiceImpl implements BrandService {

    private final BrandRepository brandRepository;

    public BrandServiceImpl(BrandRepository brandRepository) {
        this.brandRepository = brandRepository;
    }

    /**
     * Create a new brand.
     */
    @Override
    public BrandResponse create(CreateBrandRequest request) {

        validateDuplicateBrand(request, null);

        Brand brand = new Brand();

        applyRequest(brand, request);

        Brand savedBrand = brandRepository.save(brand);

        return BrandMapper.toResponse(savedBrand);
    }

    /**
     * Retrieve all active brands.
     */
    @Override
    @Transactional(readOnly = true)
    public List<BrandResponse> list() {

        return brandRepository.findAllByActiveTrueOrderByNameAsc()
            .stream()
            .map(BrandMapper::toResponse)
            .toList();
    }

    /**
     * Retrieve a brand using its public UUID.
     */
    @Override
    @Transactional(readOnly = true)
    public BrandResponse get(UUID brandId) {

        Brand brand = findBrandByPublicId(brandId);

        if (!brand.isActive()) {
            throw new ResourceNotFoundException(
                "Active brand not found: " + brandId
            );
        }

        return BrandMapper.toResponse(brand);
    }

    /**
     * Update an existing active brand.
     */
    @Override
    public BrandResponse update(
        UUID brandId,
        CreateBrandRequest request) {

        Brand brand = findBrandByPublicId(brandId);

        if (!brand.isActive()) {
            throw new BadRequestException(
                "Inactive brand cannot be updated"
            );
        }

        validateDuplicateBrand(request, brand.getId());

        applyRequest(brand, request);

        Brand updatedBrand = brandRepository.save(brand);

        return BrandMapper.toResponse(updatedBrand);
    }

    /**
     * Soft-deactivate a brand.
     */
    @Override
    public void deactivate(UUID brandId) {

        Brand brand = findBrandByPublicId(brandId);

        if (!brand.isActive()) {
            throw new BadRequestException(
                "Brand is already inactive"
            );
        }

        brand.setActive(false);

        brandRepository.save(brand);
    }

    /**
     * Find brand using public UUID.
     */
    private Brand findBrandByPublicId(UUID brandId) {

        return brandRepository.findByPublicId(brandId)
            .orElseThrow(() ->
                new ResourceNotFoundException(
                    "Brand not found: " + brandId
                )
            );
    }

    /**
     * Validate duplicate brand name and slug.
     */
    private void validateDuplicateBrand(
        CreateBrandRequest request,
        Long currentBrandId) {

        boolean duplicateSlug;
        boolean duplicateName;

        if (currentBrandId == null) {

            duplicateSlug =
                brandRepository.existsBySlug(request.slug());

            duplicateName =
                brandRepository.existsByNameIgnoreCase(request.name());

        } else {

            duplicateSlug =
                brandRepository.existsBySlugAndIdNot(
                    request.slug(),
                    currentBrandId
                );

            duplicateName =
                brandRepository.existsByNameIgnoreCaseAndIdNot(
                    request.name(),
                    currentBrandId
                );
        }

        if (duplicateSlug || duplicateName) {
            throw new BadRequestException(
                "Brand name or slug already exists"
            );
        }
    }

    /**
     * Apply request data to Brand entity.
     */
    private void applyRequest(
        Brand brand,
        CreateBrandRequest request) {

        brand.setName(request.name().trim());
        brand.setSlug(request.slug().trim());
        brand.setDescription(
            request.description() != null
                ? request.description().trim()
                : null
        );
        brand.setLogoKey(
            request.logoKey() != null
                ? request.logoKey().trim()
                : null
        );
    }
}
