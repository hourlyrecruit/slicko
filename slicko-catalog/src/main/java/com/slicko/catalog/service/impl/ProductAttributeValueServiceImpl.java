
package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.request.SaveProductAttributeValueRequest;
import com.slicko.catalog.dto.response.ProductAttributeValueResponse;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.entity.ProductAttribute;
import com.slicko.catalog.entity.ProductAttributeValue;
import com.slicko.catalog.repository.ProductAttributeRepository;
import com.slicko.catalog.repository.ProductAttributeValueRepository;
import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.service.ProductAttributeValueService;
import com.slicko.catalog.exception.BadRequestException;
import com.slicko.catalog.exception.ResourceNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ProductAttributeValueServiceImpl
    implements ProductAttributeValueService {

    private final ProductAttributeValueRepository valueRepository;
    private final ProductAttributeRepository attributeRepository;
    private final ProductRepository productRepository;

    public ProductAttributeValueServiceImpl(
        ProductAttributeValueRepository valueRepository,
        ProductAttributeRepository attributeRepository,
        ProductRepository productRepository) {

        this.valueRepository = valueRepository;
        this.attributeRepository = attributeRepository;
        this.productRepository = productRepository;
    }

    @Override
    public ProductAttributeValueResponse save(
        UUID productId,
        UUID sellerId,
        SaveProductAttributeValueRequest request) {

        Product product = getSellerProduct(productId, sellerId);

        ProductAttribute attribute = getAttribute(request.attributeId());

        validateAttributeCategory(product, attribute);
        validateValue(attribute, request.value());

        if (valueRepository.existsByProductIdAndAttributeId(
            product.getId(), attribute.getId())) {

            throw new BadRequestException(
                "This attribute is already assigned to the product"
            );
        }

        ProductAttributeValue entity = new ProductAttributeValue();
        entity.setProduct(product);
        entity.setAttribute(attribute);
        entity.setValue(request.value().trim());

        ProductAttributeValue saved = valueRepository.save(entity);

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductAttributeValueResponse> getByProduct(
        UUID productId,
        UUID sellerId) {

        Product product = getSellerProduct(productId, sellerId);

        return valueRepository
            .findAllByProductIdOrderByIdAsc(product.getId())
            .stream()
            .map(this::toResponse)
            .toList();
    }

    @Override
    public ProductAttributeValueResponse update(
        UUID productId,
        UUID sellerId,
        UUID attributeId,
        SaveProductAttributeValueRequest request) {

        Product product = getSellerProduct(productId, sellerId);

        if (!attributeId.equals(request.attributeId())) {
            throw new BadRequestException(
                "Path attribute ID and request attribute ID must match"
            );
        }

        ProductAttribute attribute = getAttribute(attributeId);

        validateAttributeCategory(product, attribute);
        validateValue(attribute, request.value());

        ProductAttributeValue entity = valueRepository
            .findByProductIdAndAttributeId(
                product.getId(),
                attribute.getId()
            )
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product attribute value not found"
            ));

        entity.setValue(request.value().trim());

        return toResponse(valueRepository.save(entity));
    }

    @Override
    public void delete(
        UUID productId,
        UUID sellerId,
        UUID attributeId) {

        Product product = getSellerProduct(productId, sellerId);
        ProductAttribute attribute = getAttribute(attributeId);

        ProductAttributeValue entity = valueRepository
            .findByProductIdAndAttributeId(
                product.getId(),
                attribute.getId()
            )
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product attribute value not found"
            ));

        valueRepository.delete(entity);
    }

    private Product getSellerProduct(UUID productId, UUID sellerId) {

        return productRepository
            .findByPublicIdAndSellerId(productId, sellerId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product not found for this seller"
            ));
    }

    private ProductAttribute getAttribute(UUID attributeId) {

        return attributeRepository
            .findByPublicId(attributeId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product attribute not found"
            ));
    }

    private void validateAttributeCategory(
        Product product,
        ProductAttribute attribute) {

        // Global attributes can be used by any product.
        if (attribute.getCategory() == null) {
            return;
        }

        if (product.getCategory() == null ||
            !product.getCategory().getId()
                .equals(attribute.getCategory().getId())) {

            throw new BadRequestException(
                "This attribute does not belong to the product category"
            );
        }

        if (!attribute.getCategory().isActive()) {
            throw new BadRequestException(
                "Inactive category attributes cannot be assigned"
            );
        }
    }

    private void validateValue(
        ProductAttribute attribute,
        String value) {

        if (value == null || value.isBlank()) {
            throw new BadRequestException(
                "Attribute value cannot be empty"
            );
        }

        String dataType = attribute.getDataType().name();

        try {
            switch (dataType) {
                case "STRING":
                case "TEXT":
                    break;

                case "NUMBER":
                    new java.math.BigDecimal(value.trim());
                    break;

                case "BOOLEAN":
                    if (!value.equalsIgnoreCase("true") &&
                        !value.equalsIgnoreCase("false")) {
                        throw new IllegalArgumentException();
                    }
                    break;

                case "DATE":
                    LocalDate.parse(value.trim());
                    break;

                default:
                    throw new BadRequestException(
                        "Unsupported attribute data type: " + dataType
                    );
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException(
                "Invalid value for attribute type " + dataType
            );
        }
    }

    private ProductAttributeValueResponse toResponse(
        ProductAttributeValue entity) {

        ProductAttribute attribute = entity.getAttribute();

        return new ProductAttributeValueResponse(
            entity.getPublicId(),
            entity.getProduct().getPublicId(),
            attribute.getPublicId(),
            attribute.getName(),
            attribute.getCode(),
            entity.getValue(),
            entity.getCreatedAt(),
            entity.getUpdatedAt()
        );
    }
}
