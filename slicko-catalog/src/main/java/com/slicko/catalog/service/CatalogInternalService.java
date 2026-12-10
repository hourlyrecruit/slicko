package com.slicko.catalog.service;

import com.slicko.catalog.dto.request.CheckoutValidationRequest;
import com.slicko.catalog.dto.response.CheckoutValidationResponse;
import com.slicko.catalog.dto.response.VariantLookupResponse;
import java.util.List;

public interface CatalogInternalService {
    CheckoutValidationResponse checkoutValidation(CheckoutValidationRequest request);

    List<VariantLookupResponse> variantLookup(List<String> skus);

    VariantLookupResponse variantBySku(String sku);
}
