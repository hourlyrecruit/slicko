package com.slicko.shipping.messaging.consumer;

import com.slicko.common.event.EventTypes;
import com.slicko.common.event.Topics;
import com.slicko.shipping.entity.ProcessedEvent;
import com.slicko.shipping.enums.FulfilmentType;
import com.slicko.shipping.repository.ProcessedEventRepository;
import com.slicko.shipping.service.ShipmentService;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumes slicko.order.order.v1 (shipping-service.md s7.2): SELLER_ORDER_CONFIRMED pre-creates a shipment for
 * PLATFORM_ARRANGED orders only (configurable), ORDER_CANCELLED cancels an undispatched shipment,
 * SELLER_ORDER_STATUS_CHANGED needs no action. Idempotent through processed_events.
 */
@Component
public class SellerOrderConfirmedListener {
    private static final Logger log = LoggerFactory.getLogger(SellerOrderConfirmedListener.class);
    static final String GROUP = "shipping-service";

    private final JsonMapper json;
    private final ProcessedEventRepository processed;
    private final ShipmentService shipmentService;
    private final TransactionTemplate tx;
    private final boolean autoCreate;

    public SellerOrderConfirmedListener(JsonMapper json, ProcessedEventRepository processed, ShipmentService shipmentService,
                                        TransactionTemplate tx,
                                        @Value("${slicko.shipping.auto-create-on-confirmation:false}") boolean autoCreate) {
        this.json = json; this.processed = processed; this.shipmentService = shipmentService; this.tx = tx; this.autoCreate = autoCreate;
    }

    @KafkaListener(topics = Topics.ORDER)
    public void onMessage(ConsumerRecord<String, String> record, Acknowledgment ack) {
        handle(record.value());
        ack.acknowledge();
    }

    @SuppressWarnings("unchecked")
    void handle(String raw) {
        Map<String, Object> env = json.readValue(raw, Map.class);
        String eventType = str(env.get("eventType"));
        if (!EventTypes.SELLER_ORDER_CONFIRMED.equals(eventType) && !EventTypes.ORDER_CANCELLED.equals(eventType)) {
            return;                                           // other order events: no action (informational)
        }
        UUID eventId = UUID.fromString(str(env.get("eventId")));
        Map<String, Object> payload = env.get("payload") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        try {
            tx.executeWithoutResult(status -> {
                if (processed.existsByConsumerGroupAndEventId(GROUP, eventId)) return;   // duplicate delivery
                processed.saveAndFlush(new ProcessedEvent(GROUP, eventId, eventType, str(env.get("aggregateId"))));
                if (EventTypes.SELLER_ORDER_CONFIRMED.equals(eventType)) {
                    if (autoCreate && FulfilmentType.PLATFORM_ARRANGED.name().equals(str(payload.get("fulfilmentType")))) {
                        shipmentService.preCreatePlatformArranged(uuid(payload.get("orderId")),
                                uuid(payload.get("sellerOrderId")), uuid(payload.get("sellerId")));
                    }
                } else {
                    shipmentService.cancelUndispatched(uuid(payload.get("orderId")), uuid(payload.get("sellerOrderId")));
                }
            });
        } catch (DataIntegrityViolationException e) {
            log.info("Concurrent duplicate of event {} ignored", eventId);
        }
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }
    private static UUID uuid(Object o) { return o == null ? null : UUID.fromString(o.toString()); }
}
