package com.slicko.catalog.mapper;

import com.slicko.catalog.dto.response.ProductResponse;
import com.slicko.catalog.entity.Product;

import com.slicko.catalog.dto.response.ProductSummaryResponse;

public final class ProductMapper {

    public static ProductSummaryResponse toSummary(com.slicko.catalog.entity.Product product, String primaryImageKey) {
        if (product == null) return null;
        return new ProductSummaryResponse(
            product.getPublicId(),
            product.getName(),
            product.getSlug(),
            product.getCategory() == null ? null : product.getCategory().getPublicId(),
            product.getBrand() == null ? null : product.getBrand().getName(),
            product.getSellerId(),
            null,
            product.getMinPricePaise(),
            product.getMaxPricePaise(),
            product.getCurrency(),
            primaryImageKey,
            null
        );
    }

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
            product.getShortDescription(),
            product.getDescription(),
            product.getStatus(),
            product.getRejectionReasonCode(),
            product.getRejectionReason(),
            product.getCurrency(),
            product.isReturnable(),
            product.getCategory() == null
                ? null
                : product.getCategory().getPublicId(),
            product.getBrand() == null
                ? null
                : product.getBrand().getPublicId(),
            product.getTaxRateBps(),
            product.getTaxCode(),
            product.getMinPricePaise(),
            product.getMaxPricePaise(),
            product.getSubmittedAt(),
            product.getApprovedAt(),
            product.getApprovedBy(),
            product.getPublishedAt()
        );
    }
}
