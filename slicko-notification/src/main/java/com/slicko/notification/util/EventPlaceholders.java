package com.slicko.notification.util;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Documented payload fields per event (the event contract). Template placeholders must come from this set (F-NOT-07). */
public final class EventPlaceholders {
    private EventPlaceholders() {}
    private static final Set<String> ENVELOPE = Set.of("eventId", "eventType", "occurredAt");
    private static final Map<String, Set<String>> CONTRACT = new HashMap<>();
    static {
        CONTRACT.put("USER_REGISTERED", Set.of("userId", "email", "firstName", "lastName", "registeredAt"));
        CONTRACT.put("USER_EMAIL_VERIFIED", Set.of("userId", "email", "verifiedAt"));
        CONTRACT.put("PASSWORD_RESET_COMPLETED", Set.of("userId", "resetAt"));
        CONTRACT.put("ACCOUNT_LOCKED", Set.of("userId", "email", "lockedUntil", "failedAttempts"));
        CONTRACT.put("USER_ROLE_CHANGED", Set.of("userId", "changeType", "roleCode", "changedAt"));
        CONTRACT.put("SELLER_APPLICATION_SUBMITTED", Set.of("sellerId", "applicationId", "authUserId", "businessName", "businessType", "submittedAt"));
        CONTRACT.put("SELLER_APPROVED", Set.of("sellerId", "authUserId", "businessName", "fulfilmentType", "approvedAt", "approvedBy"));
        CONTRACT.put("SELLER_REJECTED", Set.of("sellerId", "authUserId", "reasonCode", "reason", "rejectedAt"));
        CONTRACT.put("SELLER_SUSPENDED", Set.of("sellerId", "authUserId", "reasonCode", "reason", "suspendedAt", "blockFulfilment"));
        CONTRACT.put("SELLER_REINSTATED", Set.of("sellerId", "authUserId", "reinstatedAt"));
        CONTRACT.put("PRODUCT_APPROVED", Set.of("productId", "sellerId", "approvedAt", "approvedBy"));
        CONTRACT.put("PRODUCT_REJECTED", Set.of("productId", "sellerId", "reasonCode", "reason"));
        CONTRACT.put("LOW_STOCK_THRESHOLD_REACHED", Set.of("sellerId", "sku", "availableQuantity", "threshold"));
        CONTRACT.put("ORDER_CREATED", Set.of("orderId", "orderNumber", "customerAuthUserId", "amountPaise", "currency"));
        CONTRACT.put("ORDER_CONFIRMED", Set.of("orderId", "orderNumber", "confirmedAt"));
        CONTRACT.put("SELLER_ORDER_CONFIRMED", Set.of("orderId", "sellerOrderId", "sellerId"));
        CONTRACT.put("SELLER_ORDER_STATUS_CHANGED", Set.of("orderId", "sellerOrderId", "sellerId", "fromStatus", "toStatus", "occurredAt"));
        CONTRACT.put("ORDER_PARTIALLY_FULFILLED", Set.of("orderId"));
        CONTRACT.put("ORDER_COMPLETED", Set.of("orderId", "completedAt"));
        CONTRACT.put("ORDER_CANCELLED", Set.of("orderId", "sellerOrderId", "cancelledBy", "reasonCode", "cancelledAmountPaise"));
        CONTRACT.put("ORDER_REFUND_PENDING", Set.of("orderId", "sellerOrderId", "refundRequestId", "amountPaise"));
        CONTRACT.put("ORDER_REFUNDED", Set.of("orderId", "sellerOrderId", "refundId", "amountPaise"));
        CONTRACT.put("PAYMENT_SUCCESSFUL", Set.of("paymentId", "orderId", "amountPaise", "currency", "gatewayPaymentId", "capturedAt", "method"));
        CONTRACT.put("PAYMENT_FAILED", Set.of("paymentId", "orderId", "failureCode", "failureReason", "failedAt"));
        CONTRACT.put("REFUND_COMPLETED", Set.of("refundId", "paymentId", "orderId", "sellerOrderId", "amountPaise", "processedAt"));
        CONTRACT.put("REFUND_FAILED", Set.of("refundId", "paymentId", "orderId", "amountPaise", "failureReason", "attempts"));
        CONTRACT.put("SHIPMENT_CREATED", Set.of("shipmentId", "orderId", "sellerOrderId", "sellerId", "fulfilmentType", "carrierName", "trackingNumber"));
        CONTRACT.put("ORDER_SHIPPED", Set.of("shipmentId", "orderId", "sellerOrderId", "shippedAt", "carrierName", "trackingNumber"));
        CONTRACT.put("ORDER_DELIVERED", Set.of("shipmentId", "orderId", "sellerOrderId", "deliveredAt"));
        CONTRACT.put("SHIPMENT_DELIVERY_FAILED", Set.of("shipmentId", "orderId", "sellerOrderId", "attemptAt", "reason"));
        CONTRACT.put("COMMISSION_CALCULATED", Set.of("sellerOrderId", "sellerId", "grossAmountPaise", "commissionAmountPaise", "rateBps", "currency"));
        CONTRACT.put("COMMISSION_ADJUSTED", Set.of("sellerOrderId", "sellerId", "adjustmentAmountPaise", "reasonCode"));
        CONTRACT.put("SETTLEMENT_CREATED", Set.of("settlementId", "settlementNumber", "sellerId", "netPayablePaise", "period"));
        CONTRACT.put("SETTLEMENT_PAID", Set.of("settlementId", "sellerId", "netPayablePaise", "paidAt", "paymentReference"));
        CONTRACT.put("NOTIFICATION_PERMANENTLY_FAILED", Set.of("notificationId", "eventId", "eventType", "recipientType", "templateCode", "attempts", "lastError"));
    }

    public static boolean isKnown(String eventType) { return CONTRACT.containsKey(eventType); }

    /** True when the placeholder is a documented field of the event (or an envelope field). */
    public static boolean isAllowed(String eventType, String placeholder) {
        Set<String> fields = CONTRACT.get(eventType);
        return fields != null && (fields.contains(placeholder) || ENVELOPE.contains(placeholder));
    }
}
