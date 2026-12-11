
package com.slicko.inventory.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;
import java.util.UUID;

@FeignClient(
    name = "slicko-catalog",
    path = "/internal/v1/catalog"
)
public interface CatalogServiceClient {

    /**
     * Fetch product details using Product ID.
     */
    @GetMapping("/products/{productId}")
    Map<String, Object> getProductById(
        @PathVariable("productId") UUID productId
    );

    /**
     * Fetch product details using SKU.
     */
    @GetMapping("/products/sku/{sku}")
    Map<String, Object> getProductBySku(
        @PathVariable("sku") String sku
    );

}
