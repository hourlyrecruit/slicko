package com.slicko.shipping.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;

/** Order detail as returned to its owner (Order GET /api/v1/orders/{orderId}); only the fields tracking needs. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderView(UUID orderId, List<SellerOrderView> sellerOrders) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SellerOrderView(UUID sellerOrderId, String sellerName) {}
}
