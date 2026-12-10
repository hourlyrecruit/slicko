package com.slicko.catalog.dto.response;

import com.slicko.catalog.enums.ModerationReasonCode;
import com.slicko.catalog.enums.ProductStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProductResponse(
        UUID productId,
        UUID sellerId,
        String name,
        String slug,
        String shortDescription,
        String description,
        ProductStatus status,
        ModerationReasonCode rejectionReasonCode,
        String rejectionReason,
        String currency,
        Boolean isReturnable,
        UUID categoryId,
        UUID brandId,
        Integer taxRateBps,
        String taxCode,
        Long minPricePaise,
        Long maxPricePaise,
        OffsetDateTime submittedAt,
        OffsetDateTime approvedAt,
        UUID approvedBy,
        OffsetDateTime publishedAt
) {
}
