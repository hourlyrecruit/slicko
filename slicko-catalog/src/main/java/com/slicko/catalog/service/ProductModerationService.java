package com.slicko.catalog.service;

import com.slicko.catalog.dto.response.ProductResponse;
import org.springframework.data.domain.Page;

import java.util.UUID;

public interface ProductModerationService {
    Page<ProductResponse> queue(int page, int size);

    ProductResponse approve(UUID productId, String note);

    ProductResponse reject(UUID productId, String reasonCode, String reason);

    ProductResponse deactivate(UUID productId, String reason);
}
