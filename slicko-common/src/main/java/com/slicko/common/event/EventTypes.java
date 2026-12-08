package com.slicko.common.event;

/**
 * Event type names for the approved MVP (docs/slicko/04-INTEGRATION/kafka-events.md).
 * 50 event types across 10 topics. Add new ones here and in the documentation in the same change.
 */
public final class EventTypes {
    private EventTypes() {}

    // ---- auth (slicko.auth.user.v1) ----
    public static final String USER_REGISTERED            = "USER_REGISTERED";
    public static final String USER_EMAIL_VERIFIED        = "USER_EMAIL_VERIFIED";
    public static final String PASSWORD_RESET_COMPLETED   = "PASSWORD_RESET_COMPLETED";
    public static final String ACCOUNT_LOCKED             = "ACCOUNT_LOCKED";
    public static final String USER_ROLE_CHANGED          = "USER_ROLE_CHANGED";

    // ---- user (slicko.user.profile.v1) ----
    public static final String CUSTOMER_PROFILE_CREATED   = "CUSTOMER_PROFILE_CREATED";

    // ---- seller (slicko.seller.seller.v1) ----
    public static final String SELLER_APPLICATION_SUBMITTED = "SELLER_APPLICATION_SUBMITTED";
    public static final String SELLER_APPROVED              = "SELLER_APPROVED";
    public static final String SELLER_REJECTED              = "SELLER_REJECTED";
    public static final String SELLER_SUSPENDED             = "SELLER_SUSPENDED";
    public static final String SELLER_REINSTATED            = "SELLER_REINSTATED";
    public static final String SELLER_DEACTIVATED           = "SELLER_DEACTIVATED";

    // ---- catalog (slicko.catalog.product.v1) ----
    public static final String PRODUCT_CREATED            = "PRODUCT_CREATED";
    public static final String PRODUCT_UPDATED            = "PRODUCT_UPDATED";
    public static final String PRODUCT_SUBMITTED_FOR_REVIEW = "PRODUCT_SUBMITTED_FOR_REVIEW";
    public static final String PRODUCT_APPROVED           = "PRODUCT_APPROVED";
    public static final String PRODUCT_REJECTED           = "PRODUCT_REJECTED";
    public static final String PRODUCT_ACTIVATED          = "PRODUCT_ACTIVATED";
    public static final String PRODUCT_DEACTIVATED        = "PRODUCT_DEACTIVATED";

    // ---- inventory (slicko.inventory.inventory.v1) ----
    public static final String INVENTORY_RESERVED         = "INVENTORY_RESERVED";
    public static final String INVENTORY_REJECTED         = "INVENTORY_REJECTED";
    public static final String INVENTORY_COMMITTED        = "INVENTORY_COMMITTED";
    public static final String INVENTORY_RELEASED         = "INVENTORY_RELEASED";
    public static final String STOCK_ADJUSTED             = "STOCK_ADJUSTED";
    public static final String LOW_STOCK_THRESHOLD_REACHED = "LOW_STOCK_THRESHOLD_REACHED";

    // ---- order (slicko.order.order.v1) ----
    public static final String ORDER_CREATED              = "ORDER_CREATED";
    public static final String ORDER_CONFIRMED            = "ORDER_CONFIRMED";
    public static final String SELLER_ORDER_CONFIRMED     = "SELLER_ORDER_CONFIRMED";
    public static final String SELLER_ORDER_STATUS_CHANGED = "SELLER_ORDER_STATUS_CHANGED";
    public static final String ORDER_PARTIALLY_FULFILLED  = "ORDER_PARTIALLY_FULFILLED";
    public static final String ORDER_COMPLETED            = "ORDER_COMPLETED";
    public static final String ORDER_CANCELLED            = "ORDER_CANCELLED";
    public static final String ORDER_REFUND_PENDING       = "ORDER_REFUND_PENDING";
    public static final String ORDER_REFUNDED             = "ORDER_REFUNDED";

    // ---- payment (slicko.payment.payment.v1) ----
    public static final String PAYMENT_INITIATED          = "PAYMENT_INITIATED";
    public static final String PAYMENT_SUCCESSFUL         = "PAYMENT_SUCCESSFUL";
    public static final String PAYMENT_FAILED             = "PAYMENT_FAILED";
    public static final String PAYMENT_EXPIRED            = "PAYMENT_EXPIRED";
    public static final String REFUND_INITIATED           = "REFUND_INITIATED";
    public static final String REFUND_COMPLETED           = "REFUND_COMPLETED";
    public static final String REFUND_FAILED              = "REFUND_FAILED";

    // ---- commission (slicko.commission.commission.v1) ----
    public static final String COMMISSION_CALCULATED      = "COMMISSION_CALCULATED";
    public static final String COMMISSION_ADJUSTED        = "COMMISSION_ADJUSTED";
    public static final String SETTLEMENT_CREATED         = "SETTLEMENT_CREATED";
    public static final String SETTLEMENT_PAID            = "SETTLEMENT_PAID";

    // ---- shipping (slicko.shipping.shipment.v1) ----
    public static final String SHIPMENT_CREATED           = "SHIPMENT_CREATED";
    public static final String ORDER_SHIPPED              = "ORDER_SHIPPED";
    public static final String ORDER_DELIVERED            = "ORDER_DELIVERED";
    public static final String SHIPMENT_DELIVERY_FAILED   = "SHIPMENT_DELIVERY_FAILED";

    // ---- notification (slicko.notification.notification.v1) ----
    public static final String NOTIFICATION_PERMANENTLY_FAILED = "NOTIFICATION_PERMANENTLY_FAILED";
}
