package com.slicko.order.client;

import org.springframework.cloud.openfeign.FeignClient;

/**
 * Typed REST client to slicko-catalog, used at checkout to validate products, variants and prices
 * before snapshots are written. Resolved by static URL (PD-34).
 * TODO: declare methods per the catalog service's API contract.
 * Checkout fails closed: an unavailable catalog rejects the checkout instead of guessing a price.
 */
@FeignClient(name = "slicko-catalog", url = "${slicko.services.catalog-url:http://localhost:8084}")
public interface ProductClient {
}
