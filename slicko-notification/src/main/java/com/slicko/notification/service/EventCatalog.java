package com.slicko.notification.service;

import com.slicko.notification.enums.MessageCategory;
import com.slicko.notification.enums.RecipientType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
* Which consumed event produces which notification, per recipient (notification-service.md s7.1), and whether it is
* essential (always sent) or an optional update governed by preferences (F-NOT-05, F-NOT-08; confirmed in PD-29).
* Generated from the documented event table; the default templates are seeded by migration V2.
*/
public final class EventCatalog {
    private EventCatalog() {}

    public record Rule(RecipientType recipientType, MessageCategory category) {}

    private static final Map<String, List<Rule>> RULES = new LinkedHashMap<>();
    static {
        RULES.put("USER_REGISTERED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("USER_EMAIL_VERIFIED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("PASSWORD_RESET_COMPLETED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("ACCOUNT_LOCKED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("USER_ROLE_CHANGED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("SELLER_APPLICATION_SUBMITTED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL), new Rule(RecipientType.ADMIN, MessageCategory.ESSENTIAL)));
        RULES.put("SELLER_APPROVED", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("SELLER_REJECTED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("SELLER_SUSPENDED", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("SELLER_REINSTATED", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("PRODUCT_APPROVED", List.of(new Rule(RecipientType.SELLER, MessageCategory.PRODUCT_UPDATES)));
        RULES.put("PRODUCT_REJECTED", List.of(new Rule(RecipientType.SELLER, MessageCategory.PRODUCT_UPDATES)));
        RULES.put("LOW_STOCK_THRESHOLD_REACHED", List.of(new Rule(RecipientType.SELLER, MessageCategory.PRODUCT_UPDATES)));
        RULES.put("ORDER_CREATED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("ORDER_CONFIRMED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("SELLER_ORDER_CONFIRMED", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("SELLER_ORDER_STATUS_CHANGED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ORDER_UPDATES)));
        RULES.put("ORDER_PARTIALLY_FULFILLED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ORDER_UPDATES)));
        RULES.put("ORDER_COMPLETED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("ORDER_CANCELLED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL), new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("ORDER_REFUND_PENDING", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("ORDER_REFUNDED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL), new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("PAYMENT_SUCCESSFUL", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("PAYMENT_FAILED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("REFUND_COMPLETED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("REFUND_FAILED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL), new Rule(RecipientType.ADMIN, MessageCategory.ESSENTIAL)));
        RULES.put("SHIPMENT_CREATED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("ORDER_SHIPPED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("ORDER_DELIVERED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("SHIPMENT_DELIVERY_FAILED", List.of(new Rule(RecipientType.CUSTOMER, MessageCategory.ESSENTIAL)));
        RULES.put("COMMISSION_CALCULATED", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("COMMISSION_ADJUSTED", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("SETTLEMENT_CREATED", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
        RULES.put("SETTLEMENT_PAID", List.of(new Rule(RecipientType.SELLER, MessageCategory.ESSENTIAL)));
    }

    public static List<Rule> rulesFor(String eventType) { return RULES.getOrDefault(eventType, List.of()); }
    public static boolean isKnownEventType(String eventType) { return RULES.containsKey(eventType); }
    public static Set<String> eventTypes() { return RULES.keySet(); }
}
