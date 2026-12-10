package com.slicko.commission.messaging.consumer;

import com.slicko.commission.dto.event.OrderCancelledPayload;
import com.slicko.commission.dto.event.RefundCompletedPayload;
import com.slicko.commission.dto.event.SellerOrderConfirmedPayload;
import com.slicko.commission.service.AdjustmentService;
import com.slicko.commission.service.CommissionPostingService;
import com.slicko.commission.service.EarningsEligibilityService;
import com.slicko.common.event.EventTypes;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Records the eventId and applies the effect in ONE transaction, so a failure rolls back both. */
@Component
public class CommissionEventHandler {

    private static final Set<String> HANDLED = Set.of(EventTypes.SELLER_ORDER_CONFIRMED,
        EventTypes.SELLER_ORDER_STATUS_CHANGED, EventTypes.ORDER_DELIVERED,
        EventTypes.ORDER_CANCELLED, EventTypes.REFUND_COMPLETED);

    private final CommissionPostingService posting;
    private final EarningsEligibilityService eligibility;
    private final AdjustmentService adjustments;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public CommissionEventHandler(CommissionPostingService posting, EarningsEligibilityService eligibility,
                                  AdjustmentService adjustments, JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.posting = posting;
        this.eligibility = eligibility;
        this.adjustments = adjustments;
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void handle(String message) {
        JsonNode event = objectMapper.readTree(message);
        String type = event.path("eventType").asString("");
        if (!HANDLED.contains(type)) return;

        UUID eventId = UUID.fromString(event.path("eventId").asString(""));
        int inserted = jdbc.update("insert into processed_events (event_id, consumer) values (?, ?) "
            + "on conflict (event_id) do nothing", eventId, "commission-service");
        if (inserted == 0) return;

        JsonNode payload = event.path("payload");
        switch (type) {
            case EventTypes.SELLER_ORDER_CONFIRMED -> posting.post(
                objectMapper.treeToValue(payload, SellerOrderConfirmedPayload.class), occurredAt(event));
            case EventTypes.ORDER_DELIVERED -> eligibility.markDelivered(sellerOrderId(payload), occurredAt(event));
            case EventTypes.SELLER_ORDER_STATUS_CHANGED -> {
                if ("DELIVERED".equals(payload.path("toStatus").asString(""))) {
                    eligibility.markDelivered(sellerOrderId(payload), occurredAt(event));
                }
            }
            case EventTypes.ORDER_CANCELLED -> adjustments.applyCancellation(
                objectMapper.treeToValue(payload, OrderCancelledPayload.class));
            case EventTypes.REFUND_COMPLETED -> adjustments.applyRefund(
                objectMapper.treeToValue(payload, RefundCompletedPayload.class));
            default -> { }
        }
    }

    private static UUID sellerOrderId(JsonNode payload) {
        return UUID.fromString(payload.path("sellerOrderId").asString(""));
    }

    private static Instant occurredAt(JsonNode event) {
        return Instant.parse(event.path("occurredAt").asString(""));
    }
}
