package com.slicko.catalog.dto.response;

import java.util.List;
import java.util.UUID;

public record ProductDetailResponse(
        UUID productId,
        String name,
        String slug,
        String shortDescription,
        String description,
        UUID categoryId,
        UUID brandId,
        String brandName,
        UUID sellerId,
        String sellerName,
        String status,
        Long minPricePaise,
        Long maxPricePaise,
        String currency,
        Integer taxRateBps,
        String taxCode,
        Boolean isReturnable,
        List<VariantResponse> variants,
        List<ImageResponse> images,
        List<AttributeResponse> attributes
) {
    public record VariantResponse(
            UUID variantId, String sku, String variantName, Long pricePaise, Long mrpPaise,
            String currency, Integer taxRateBps, Integer weightGrams, Boolean isDefault, String status) {}
    public record ImageResponse(UUID imageId, String storageKey, String altText, Integer sortOrder, Boolean isPrimary) {}
    public record AttributeResponse(String code, String name, String dataType, Object value) {}
}
