
package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.SaveProductAttributeValueRequest;
import com.slicko.catalog.dto.response.ProductAttributeValueResponse;

import java.util.List;
import java.util.UUID;

public interface ProductAttributeValueService {

    ProductAttributeValueResponse save(
        UUID productId,
        UUID sellerId,
        SaveProductAttributeValueRequest request
    );

    List<ProductAttributeValueResponse> getByProduct(
        UUID productId,
        UUID sellerId
    );

    ProductAttributeValueResponse update(
        UUID productId,
        UUID sellerId,
        UUID attributeId,
        SaveProductAttributeValueRequest request
    );

    void delete(
        UUID productId,
        UUID sellerId,
        UUID attributeId
    );
}
