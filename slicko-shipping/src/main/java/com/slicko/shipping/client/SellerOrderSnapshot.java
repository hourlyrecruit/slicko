package com.slicko.shipping.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

/** Seller order facts needed for a shipment (Order GET /internal/v1/orders/seller-orders/{id}). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SellerOrderSnapshot(UUID sellerOrderId, UUID orderId, UUID sellerId, String status, String fulfilmentType) {}
