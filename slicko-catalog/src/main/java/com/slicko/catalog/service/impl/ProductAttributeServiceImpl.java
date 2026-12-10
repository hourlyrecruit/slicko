
package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.request.CreateProductAttributeRequest;
import com.slicko.catalog.dto.response.ProductAttributeResponse;
import com.slicko.catalog.entity.Category;
import com.slicko.catalog.entity.ProductAttribute;
import com.slicko.catalog.exception.BadRequestException;
import com.slicko.catalog.exception.ResourceNotFoundException;
import com.slicko.catalog.repository.CategoryRepository;
import com.slicko.catalog.repository.ProductAttributeRepository;
import com.slicko.catalog.service.ProductAttributeService;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@Transactional
public class ProductAttributeServiceImpl
    implements ProductAttributeService {

    private final ProductAttributeRepository attributeRepository;
    private final CategoryRepository categoryRepository;

    public ProductAttributeServiceImpl(
        ProductAttributeRepository attributeRepository,
        CategoryRepository categoryRepository
    ) {
        this.attributeRepository = attributeRepository;
        this.categoryRepository = categoryRepository;
    }

    // Create attribute
    @Override
    public ProductAttributeResponse create(
        CreateProductAttributeRequest request
    ) {

        String code = normalizeCode(request.code());

        if (attributeRepository.existsByCode(code)) {
            throw new BadRequestException(
                "Attribute code already exists: " + code
            );
        }

        ProductAttribute attribute = new ProductAttribute();

        applyRequest(attribute, request, code);

        try {
            ProductAttribute savedAttribute =
                attributeRepository.saveAndFlush(attribute);

            return toResponse(savedAttribute);

        } catch (DataIntegrityViolationException exception) {
            throw new BadRequestException(
                "Attribute code already exists: " + code
            );
        }
    }

    // Get all attributes
    @Override
    @Transactional(readOnly = true)
    public List<ProductAttributeResponse> list() {

        return attributeRepository.findAllByOrderByNameAsc()
            .stream()
            .map(this::toResponse)
            .toList();
    }

    // Get attributes by category
    @Override
    @Transactional(readOnly = true)
    public List<ProductAttributeResponse> listByCategory(
        UUID categoryId
    ) {

        Category category = findCategory(categoryId);

        return attributeRepository
            .findAllByCategoryIdOrderByNameAsc(category.getId())
            .stream()
            .map(this::toResponse)
            .toList();
    }

    // Get attribute by public UUID
    @Override
    @Transactional(readOnly = true)
    public ProductAttributeResponse get(UUID attributeId) {

        ProductAttribute attribute =
            findAttributeByPublicId(attributeId);

        return toResponse(attribute);
    }

    // Get attribute by code
    @Override
    @Transactional(readOnly = true)
    public ProductAttributeResponse getByCode(String code) {

        String normalizedCode = normalizeCode(code);

        ProductAttribute attribute = attributeRepository
            .findByCode(normalizedCode)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product attribute not found: " + normalizedCode
            ));

        return toResponse(attribute);
    }

    // Update attribute
    @Override
    public ProductAttributeResponse update(
        UUID attributeId,
        CreateProductAttributeRequest request
    ) {

        ProductAttribute attribute =
            findAttributeByPublicId(attributeId);

        String code = normalizeCode(request.code());

        if (attributeRepository.existsByCodeAndIdNot(
            code,
            attribute.getId()
        )) {
            throw new BadRequestException(
                "Attribute code already exists: " + code
            );
        }

        applyRequest(attribute, request, code);

        try {
            ProductAttribute updatedAttribute =
                attributeRepository.saveAndFlush(attribute);

            return toResponse(updatedAttribute);

        } catch (DataIntegrityViolationException exception) {
            throw new BadRequestException(
                "Attribute code already exists: " + code
            );
        }
    }

    // Apply request data to entity
    private void applyRequest(
        ProductAttribute attribute,
        CreateProductAttributeRequest request,
        String code
    ) {

        if (request.name() == null || request.name().isBlank()) {
            throw new BadRequestException(
                "Attribute name is required"
            );
        }

        if (request.dataType() == null) {
            throw new BadRequestException(
                "Attribute data type is required"
            );
        }

        attribute.setName(request.name().trim());
        attribute.setCode(code);
        attribute.setDataType(request.dataType());

        attribute.setFilterable(
            Boolean.TRUE.equals(request.filterable())
        );

        if (request.categoryId() == null) {
            attribute.setCategory(null);
        } else {
            Category category = findCategory(request.categoryId());

            if (!category.isActive()) {
                throw new BadRequestException(
                    "Cannot assign an attribute to an inactive category"
                );
            }

            attribute.setCategory(category);
        }
    }

    // Find category by public UUID
    private Category findCategory(UUID categoryId) {

        return categoryRepository.findByPublicId(categoryId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Category not found: " + categoryId
            ));
    }

    // Find attribute by public UUID
    private ProductAttribute findAttributeByPublicId(
        UUID attributeId
    ) {

        return attributeRepository.findByPublicId(attributeId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product attribute not found: " + attributeId
            ));
    }

    // Normalize attribute code
    private String normalizeCode(String code) {

        if (code == null || code.isBlank()) {
            throw new BadRequestException(
                "Attribute code is required"
            );
        }

        String normalizedCode = code.trim()
            .toUpperCase(Locale.ROOT);

        if (!normalizedCode.matches("^[A-Z0-9_]{2,80}$")) {
            throw new BadRequestException(
                "Attribute code must contain 2 to 80 uppercase letters, numbers or underscores"
            );
        }

        return normalizedCode;
    }

    // Convert entity to response DTO
    private ProductAttributeResponse toResponse(
        ProductAttribute attribute
    ) {

        UUID categoryId = attribute.getCategory() != null
            ? attribute.getCategory().getPublicId()
            : null;

        return new ProductAttributeResponse(
            attribute.getPublicId(),
            categoryId,
            attribute.getName(),
            attribute.getCode(),
            attribute.getDataType(),
            attribute.isFilterable()
        );
    }
}
