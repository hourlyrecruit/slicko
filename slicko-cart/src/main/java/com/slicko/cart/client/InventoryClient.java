package com.slicko.cart.client;

import org.springframework.cloud.openfeign.FeignClient;

/**
 * Typed REST client to slicko-inventory for availability hints. Resolved by static URL (PD-34).
 * TODO: declare methods per the inventory service's API contract.
 * A cart is never blocked by an inventory outage: degrade to "availability unknown".
 */
@FeignClient(name = "slicko-inventory", url = "${slicko.services.inventory-url:http://localhost:8085}")
public interface InventoryClient {
}
