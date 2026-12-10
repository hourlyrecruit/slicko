
package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.CreateProductAttributeRequest;
import com.slicko.catalog.dto.response.ProductAttributeResponse;

import java.util.List;
import java.util.UUID;

public interface ProductAttributeService {

    ProductAttributeResponse create(
        CreateProductAttributeRequest request
    );

    List<ProductAttributeResponse> list();

    List<ProductAttributeResponse> listByCategory(
        UUID categoryId
    );

    ProductAttributeResponse get(UUID attributeId);

    ProductAttributeResponse getByCode(String code);

    ProductAttributeResponse update(
        UUID attributeId,
        CreateProductAttributeRequest request
    );
}
