package com.slicko.commission.dto.event;

import java.util.List;
import java.util.UUID;

/**
 * Payload of SELLER_ORDER_CONFIRMED (kafka-events.md 5.2). Unlisted fields are ignored.
 * categoryId is NOT in the published contract yet, so it is usually null (see CommissionPostingService).
 */
public record SellerOrderConfirmedPayload(
    UUID orderId,
    UUID sellerOrderId,
    UUID sellerId,
    String currency,
    long subtotalPaise,
    long discountPaise,
    long taxPaise,
    long shippingPaise,
    long totalPaise,
    List<Item> items) {

    public record Item(String sku, UUID categoryId) {
    }
}
