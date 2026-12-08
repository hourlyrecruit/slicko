package com.slicko.catalog.client;

import org.springframework.cloud.openfeign.FeignClient;

/**
 * Typed REST client to slicko-inventory for read-only availability display. Resolved by static URL (PD-34).
 * TODO: declare methods per the inventory service's API contract.
 * Catalog never stores stock: quantity lives only in inventory_db.
 */
@FeignClient(name = "slicko-inventory", url = "${slicko.services.inventory-url:http://localhost:8085}")
public interface InventoryClient {
}
