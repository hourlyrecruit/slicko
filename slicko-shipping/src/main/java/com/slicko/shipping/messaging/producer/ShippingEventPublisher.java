package com.slicko.shipping.messaging.producer;

import com.slicko.common.event.EventEnvelope;
import com.slicko.common.event.EventTypes;
import com.slicko.common.event.Topics;
import com.slicko.shipping.entity.Shipment;
import com.slicko.shipping.messaging.outbox.OutboxEvent;
import com.slicko.shipping.messaging.outbox.OutboxRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes shipping events to the transactional outbox (shipping-service.md s7.1). Always joins the business
 * transaction; the OutboxRelay publishes after commit. Topic slicko.shipping.shipment.v1, key = sellerOrderId.
 */
@Component
public class ShippingEventPublisher {
    static final String PRODUCER = "slicko-shipping";
    private final OutboxRepository outbox;
    private final JsonMapper json;

    public ShippingEventPublisher(OutboxRepository outbox, JsonMapper json) { this.outbox = outbox; this.json = json; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void shipmentCreated(Shipment s) {
        Map<String, Object> p = base(s);
        p.put("sellerId", s.getSellerId());
        p.put("fulfilmentType", s.getFulfilmentType().name());
        p.put("carrierName", s.getCarrierName());
        p.put("trackingNumber", s.getTrackingNumber());
        publish(EventTypes.SHIPMENT_CREATED, s, p);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void orderShipped(Shipment s) {
        Map<String, Object> p = base(s);
        p.put("shippedAt", s.getShippedAt());
        p.put("carrierName", s.getCarrierName());
        p.put("trackingNumber", s.getTrackingNumber());
        publish(EventTypes.ORDER_SHIPPED, s, p);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void orderDelivered(Shipment s) {
        Map<String, Object> p = base(s);
        p.put("deliveredAt", s.getDeliveredAt());
        publish(EventTypes.ORDER_DELIVERED, s, p);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deliveryFailed(Shipment s, Instant attemptAt, String reason) {
        Map<String, Object> p = base(s);
        p.put("attemptAt", attemptAt);
        p.put("reason", reason);
        publish(EventTypes.SHIPMENT_DELIVERY_FAILED, s, p);
    }

    private Map<String, Object> base(Shipment s) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("shipmentId", s.getPublicId());
        p.put("orderId", s.getOrderId());
        p.put("sellerOrderId", s.getSellerOrderId());
        return p;
    }

    private void publish(String eventType, Shipment s, Map<String, Object> payload) {
        String key = s.getSellerOrderId().toString();
        EventEnvelope<Map<String, Object>> env = EventEnvelope.of(eventType, 1, PRODUCER, key, payload, null);
        OutboxEvent row = new OutboxEvent();
        row.setAggregateType("SHIPMENT");
        row.setAggregateId(key);
        row.setEventType(eventType);
        row.setTopic(Topics.SHIPPING);
        row.setPayload(json.writeValueAsString(env));
        String cid = MDC.get("correlationId");
        row.setHeaders(cid == null ? "{}" : "{\"correlationId\":\"" + cid.replace("\"", "") + "\"}");
        outbox.save(row);
    }
}
