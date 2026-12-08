package com.slicko.cart.client;

import org.springframework.cloud.openfeign.FeignClient;

/**
 * Typed REST client to slicko-catalog (the Product Catalog service). Resolved by static URL,
 * because the approved architecture uses no service registry (PD-34).
 * TODO: declare methods per the catalog service's API contract.
 * Rules: GET -> retry once then degrade (availability is a hint, never a promise);
 * POST with side effects -> no automatic retry unless it carries an idempotency key; timeout 2-3 s.
 */
@FeignClient(name = "slicko-catalog", url = "${slicko.services.catalog-url:http://localhost:8084}")
public interface ProductClient {
}
