
package com.slicko.cart.client;

import com.slicko.common.error.ApiResponse;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(
    name = "slicko-catalog",
    url = "${slicko.services.catalog-url:http://localhost:8084}"
)
public interface ProductClient {

    /**
     * Retrieves product variants using their SKUs.
     *
     * Catalog is the authoritative source for product
     * information and current pricing.
     */
    @GetMapping("/internal/v1/products/variants")
    ApiResponse<List<CatalogVariantResponse>> getVariantsBySkus(
        @RequestParam("skus") String skus
    );

}
