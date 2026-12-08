package com.slicko.common.event;

/**
 * Kafka topics for the approved MVP (docs/slicko/04-INTEGRATION/kafka-events.md).
 * Naming: slicko.<domain>.<aggregate>.v1. Each has a matching .retry and .dlt topic.
 * Cart publishes no events, so it has no topic here.
 */
public final class Topics {
    private Topics() {}

    public static final String AUTH         = "slicko.auth.user.v1";
    public static final String USER         = "slicko.user.profile.v1";
    public static final String SELLER       = "slicko.seller.seller.v1";
    public static final String CATALOG      = "slicko.catalog.product.v1";
    public static final String INVENTORY    = "slicko.inventory.inventory.v1";
    public static final String ORDER        = "slicko.order.order.v1";
    public static final String PAYMENT      = "slicko.payment.payment.v1";
    public static final String COMMISSION   = "slicko.commission.commission.v1";
    public static final String SHIPPING     = "slicko.shipping.shipment.v1";
    public static final String NOTIFICATION = "slicko.notification.notification.v1";

    /** Suffix convention for retry and dead-letter topics. */
    public static String retry(String topic) { return topic + ".retry"; }
    public static String dlt(String topic)   { return topic + ".dlt"; }
}
