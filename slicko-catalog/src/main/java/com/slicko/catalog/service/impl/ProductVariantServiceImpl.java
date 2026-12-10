
package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.request.CreateProductVariantRequest;
import com.slicko.catalog.dto.request.UpdateProductVariantRequest;
import com.slicko.catalog.dto.response.ProductVariantResponse;

import com.slicko.catalog.entity.Product;
import com.slicko.catalog.entity.ProductVariant;

import com.slicko.catalog.exception.BadRequestException;
import com.slicko.catalog.exception.ResourceNotFoundException;

import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.repository.ProductVariantRepository;

import com.slicko.catalog.service.ProductVariantService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@Transactional
public class ProductVariantServiceImpl implements ProductVariantService {

    private final ProductVariantRepository variantRepository;
    private final ProductRepository productRepository;

    public ProductVariantServiceImpl(
        ProductVariantRepository variantRepository,
        ProductRepository productRepository) {

        this.variantRepository = variantRepository;
        this.productRepository = productRepository;
    }

    @Override
    public ProductVariantResponse create(
        UUID productId,
        UUID sellerId,
        CreateProductVariantRequest request) {

        Product product = getSellerProduct(productId, sellerId);

        String sku = normalizeSku(request.sku());

        if (variantRepository.existsBySku(sku)) {
            throw new BadRequestException("SKU already exists: " + sku);
        }

        validatePrice(request.pricePaise(), request.mrpPaise());

        boolean isFirstVariant =
            !variantRepository.existsByProductId(product.getId());

        boolean makeDefault =
            isFirstVariant || Boolean.TRUE.equals(request.defaultVariant());

        if (makeDefault) {
            clearDefaultVariant(product.getId());
        }

        ProductVariant variant = new ProductVariant();

        variant.setProduct(product);
        variant.setSku(sku);
        variant.setVariantName(request.variantName().trim());
        variant.setPricePaise(request.pricePaise());
        variant.setMrpPaise(request.mrpPaise());
        variant.setCurrency(request.currency().trim().toUpperCase(Locale.ROOT));
        variant.setTaxRateBps(request.taxRateBps());
        variant.setWeightGrams(request.weightGrams());
        variant.setLengthMm(request.lengthMm());
        variant.setWidthMm(request.widthMm());
        variant.setHeightMm(request.heightMm());
        variant.setStatus("ACTIVE");
        variant.setDefaultVariant(makeDefault);

        ProductVariant saved = variantRepository.save(variant);

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductVariantResponse> getByProduct(
        UUID productId,
        UUID sellerId) {

        Product product = getSellerProduct(productId, sellerId);

        return variantRepository
            .findAllByProductIdOrderByIdAsc(product.getId())
            .stream()
            .map(this::toResponse)
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProductVariantResponse getById(
        UUID productId,
        UUID variantId,
        UUID sellerId) {

        Product product = getSellerProduct(productId, sellerId);

        ProductVariant variant = getProductVariant(
            variantId,
            product.getId()
        );

        return toResponse(variant);
    }

    @Override
    public ProductVariantResponse update(
        UUID productId,
        UUID variantId,
        UUID sellerId,
        UpdateProductVariantRequest request) {

        Product product = getSellerProduct(productId, sellerId);

        ProductVariant variant = getProductVariant(
            variantId,
            product.getId()
        );

        validatePrice(request.pricePaise(), request.mrpPaise());

        variant.setVariantName(request.variantName().trim());
        variant.setPricePaise(request.pricePaise());
        variant.setMrpPaise(request.mrpPaise());
        variant.setTaxRateBps(request.taxRateBps());
        variant.setWeightGrams(request.weightGrams());
        variant.setLengthMm(request.lengthMm());
        variant.setWidthMm(request.widthMm());
        variant.setHeightMm(request.heightMm());

        return toResponse(variantRepository.save(variant));
    }

    @Override
    public ProductVariantResponse setDefault(
        UUID productId,
        UUID variantId,
        UUID sellerId) {

        Product product = getSellerProduct(productId, sellerId);

        ProductVariant variant = getProductVariant(
            variantId,
            product.getId()
        );

        if (!"ACTIVE".equals(variant.getStatus())) {
            throw new BadRequestException(
                "An inactive variant cannot be the default variant"
            );
        }

        clearDefaultVariant(product.getId());

        variant.setDefaultVariant(true);

        return toResponse(variantRepository.save(variant));
    }

    @Override
    public void deactivate(
        UUID productId,
        UUID variantId,
        UUID sellerId) {

        Product product = getSellerProduct(productId, sellerId);

        ProductVariant variant = getProductVariant(
            variantId,
            product.getId()
        );

        if ("INACTIVE".equals(variant.getStatus())) {
            return;
        }

        boolean wasDefault = variant.isDefaultVariant();

        variant.setStatus("INACTIVE");
        variant.setDefaultVariant(false);

        variantRepository.save(variant);

        if (wasDefault) {
            List<ProductVariant> activeVariants =
                variantRepository
                    .findAllByProductIdAndStatusOrderByIdAsc(
                        product.getId(),
                        "ACTIVE"
                    );

            if (!activeVariants.isEmpty()) {
                ProductVariant nextDefault = activeVariants.get(0);
                nextDefault.setDefaultVariant(true);
                variantRepository.save(nextDefault);
            }
        }

        long activeCount =
            variantRepository.countByProductIdAndStatus(
                product.getId(),
                "ACTIVE"
            );

        if (activeCount == 0) {
            // Product submission/activation must be blocked
            // until an active variant is added.
        }
    }

    private Product getSellerProduct(
        UUID productId,
        UUID sellerId) {

        return productRepository
            .findByPublicIdAndSellerId(productId, sellerId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product not found for this seller"
            ));
    }

    private ProductVariant getProductVariant(
        UUID variantId,
        Long productId) {

        return variantRepository
            .findByPublicIdAndProductId(variantId, productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product variant not found"
            ));
    }

    private void clearDefaultVariant(Long productId) {

        variantRepository
            .findByProductIdAndDefaultVariantTrue(productId)
            .ifPresent(existing -> {
                existing.setDefaultVariant(false);
                variantRepository.save(existing);
            });
    }

    private void validatePrice(Long pricePaise, Long mrpPaise) {

        if (pricePaise == null || mrpPaise == null ||
            pricePaise <= 0 || mrpPaise <= 0) {

            throw new BadRequestException(
                "Price and MRP must be greater than zero"
            );
        }

        if (pricePaise > mrpPaise) {
            throw new BadRequestException(
                "Selling price cannot be greater than MRP"
            );
        }
    }

    private String normalizeSku(String sku) {

        if (sku == null || sku.isBlank()) {
            throw new BadRequestException("SKU is required");
        }

        String normalized = sku.trim().toUpperCase(Locale.ROOT);

        if (!normalized.matches("^[A-Z0-9][A-Z0-9-]{2,63}$")) {
            throw new BadRequestException(
                "Invalid SKU. Use 3-64 uppercase letters, numbers or hyphens"
            );
        }

        return normalized;
    }

    private ProductVariantResponse toResponse(ProductVariant variant) {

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
