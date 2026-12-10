
package com.slicko.catalog.service;

import com.slicko.catalog.dto.response.ProductModerationHistoryResponse;
import com.slicko.catalog.entity.Product;

import java.util.List;
import java.util.UUID;

public interface ProductModerationHistoryService {

    void recordStatusChange(
        Product product,
        String fromStatus,
        String toStatus,
        UUID actorAuthUserId,
        String actorRole,
        String reasonCode,
        String reason,
        String correlationId
    );

    List<ProductModerationHistoryResponse> getByProduct(UUID productId);
}
