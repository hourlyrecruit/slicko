package com.slicko.order.messaging.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.entity.*;
import com.slicko.order.enums.*;
import com.slicko.order.repository.*;
import com.slicko.order.service.OrderStateMachine;
import com.slicko.order.client.InventoryClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderEventListener {
    private static final String CONSUMER_GROUP = "order-service";
    private final ObjectMapper objectMapper;
    private final ProcessedEventRepository processedEventRepository;
    private final OrderRepository orderRepository;
    private final SellerOrderRepository sellerOrderRepository;
    private final SagaRepository sagaRepository;
    private final OutboxEventRepository outboxRepository;
    private final OrderStateMachine stateMachine;
    private final InventoryClient inventoryClient;

    @KafkaListener(topics = "${spring.app.kafka.topics.payment:slicko.payment.payment.v1}",
        groupId = "${spring.kafka.consumer.group-id:order-service}")
    @Transactional
    public void consumePayment(String message, Acknowledgment acknowledgment) {
        try {
            JsonNode event = objectMapper.readTree(message);
            JsonNode payload = event.path("payload");
            UUID eventId = eventId(event);
            String eventType = eventType(event);
            requirePayload(payload);
            if (alreadyProcessed(eventId)) {
                acknowledgment.acknowledge();
                return;
            }
            UUID orderId = UUID.fromString(payload.path("orderId").asText(
                event.path("aggregateId").asText()));
            Order order = orderRepository.findByPublicId(orderId)
                .orElseThrow(() -> new IllegalStateException(
                    "Order is not committed yet; retry payment event for " + orderId));

            if ("PAYMENT_SUCCESSFUL".equals(eventType)) {
                long paid = payload.path("amountPaise").asLong(-1);
                String currency = payload.path("currency").asText("");
                String paymentId = payload.path("paymentId").asText("");
                if (paid != order.getGrandTotalPaise().longValue()
                    || !"INR".equals(currency)
                    || (order.getPaymentId() != null
                        && !order.getPaymentId().toString().equals(paymentId))) {
                    log.error("Payment amount mismatch orderId={} paid={} currency={}",
                        orderId, paid, currency);
                    SagaState saga = sagaRepository.findByOrderId(orderId).orElse(null);
                    if (saga != null) {
                        saga.setLastError("Payment reconciliation required: event amount, currency, or payment ID mismatch");
                        saga.setAttempts(saga.getAttempts() + 1);
                        sagaRepository.save(saga);
                    }
                } else if (order.getStatus() == OrderStatus.CANCELLED
                    || order.getStatus() == OrderStatus.REFUNDED
                    || order.getStatus() == OrderStatus.REFUND_PENDING) {
                    log.error("Captured payment requires reconciliation for terminal order orderId={} status={}",
                        orderId, order.getStatus());
                    SagaState saga = sagaRepository.findByOrderId(orderId).orElse(null);
                    if (saga != null) {
                        saga.setLastError("Captured payment received after order entered " + order.getStatus());
                        saga.setAttempts(saga.getAttempts() + 1);
                        sagaRepository.save(saga);
                    }
                } else {
                    SagaState saga = sagaRepository.findByOrderId(orderId).orElse(null);
                    if (saga != null && saga.getPayload() != null) {
                        JsonNode reservationPayload = objectMapper.readTree(saga.getPayload());
                        if (reservationPayload.has("reservations")) {
                            for (JsonNode reservation : reservationPayload.path("reservations")) {
                                if (reservation.has("reservationId")) {
                                    inventoryClient.commit(UUID.fromString(
                                        reservation.path("reservationId").asText()));
                                }
                            }
                        }
                    }
                    stateMachine.confirmPayment(order, null, eventId.toString());
                    if (saga != null) {
                        saga.setCurrentStep(SagaStep.CONFIRMED);
                        saga.setStatus(SagaStatus.COMPLETED);
                        saga.setCompletedAt(Instant.now());
                        sagaRepository.save(saga);
                    }
                }
            } else if ("PAYMENT_FAILED".equals(eventType)
                || "PAYMENT_EXPIRED".equals(eventType)) {
                order.setStatus(OrderStatus.CANCELLED);
                order.setCancelledAt(Instant.now());
                orderRepository.save(order);
                for (SellerOrder sellerOrder : sellerOrderRepository.findByOrder_Id(order.getId())) {
                    if (sellerOrder.getStatus() == SellerOrderStatus.CREATED) {
                        sellerOrder.setStatus(SellerOrderStatus.CANCELLED);
                        sellerOrder.setCancelledAt(Instant.now());
                        sellerOrderRepository.save(sellerOrder);
                    }
                }
                outboxRepository.save(OutboxEvent.builder()
                    .aggregateType("ORDER").aggregateId(orderId.toString())
                    .eventType("ORDER_CANCELLED").topic("slicko.order.order.v1")
                    .payload("{\"orderId\":\"" + orderId + "\",\"reasonCode\":\""
                        + eventType + "\"}").status(OutboxStatus.PENDING).build());
            } else if ("REFUND_COMPLETED".equals(eventType)) {
                order.setStatus(OrderStatus.REFUNDED);
                orderRepository.save(order);
                outboxRepository.save(OutboxEvent.builder()
                    .aggregateType("ORDER").aggregateId(orderId.toString())
                    .eventType("ORDER_REFUND_PENDING").topic("slicko.order.order.v1")
                    .payload("{\"orderId\":\"" + orderId + "\"}")
                    .status(OutboxStatus.PENDING).build());
            }
            recordProcessed(eventId, eventType, orderId);
            acknowledgment.acknowledge();
        } catch (Exception exception) {
            log.error("Could not process payment event", exception);
            throw new RuntimeException(exception);
        }
    }

    @KafkaListener(topics = "${spring.app.kafka.topics.shipping:slicko.shipping.shipment.v1}",
        groupId = "${spring.kafka.consumer.group-id:order-service}")
    @Transactional
    public void consumeShipping(String message, Acknowledgment acknowledgment) {
        try {
            JsonNode event = objectMapper.readTree(message);
            JsonNode payload = event.path("payload");
            UUID eventId = eventId(event);
            String eventType = eventType(event);
            requirePayload(payload);
            if (alreadyProcessed(eventId)) {
                acknowledgment.acknowledge();
                return;
            }
            UUID sellerOrderId = UUID.fromString(payload.path("sellerOrderId").asText(""));
            SellerOrder sellerOrder = sellerOrderRepository.findByPublicId(sellerOrderId)
                .orElseThrow(() -> new IllegalStateException(
                    "Seller order is not committed yet; retry shipping event for " + sellerOrderId));
            if ("ORDER_SHIPPED".equals(eventType)) {
                stateMachine.transitionSeller(sellerOrder, SellerOrderStatus.SHIPPED,
                    HistorySource.SYSTEM, null, "Shipment dispatched");
            } else if ("ORDER_DELIVERED".equals(eventType)) {
                stateMachine.transitionSeller(sellerOrder, SellerOrderStatus.DELIVERED,
                    HistorySource.SYSTEM, null, "Shipment delivered");
            } else if ("SHIPMENT_CREATED".equals(eventType)) {
                log.info("Shipment reference received for sellerOrderId={}", sellerOrderId);
            }
            recordProcessed(eventId, eventType, sellerOrderId);
            acknowledgment.acknowledge();
        } catch (Exception exception) {
            log.error("Could not process shipping event", exception);
            throw new RuntimeException(exception);
        }
    }

    private boolean alreadyProcessed(UUID eventId) {
        return processedEventRepository
            .findByConsumerGroupAndEventId(CONSUMER_GROUP, eventId)
            .isPresent();
    }

    private UUID eventId(JsonNode event) {
        return UUID.fromString(event.path("eventId").asText(""));
    }

    private String eventType(JsonNode event) {
        String eventType = event.path("eventType").asText("");
        if (eventType.isBlank()) {
            throw new IllegalArgumentException("Event type is required");
        }
        return eventType;
    }

    private void requirePayload(JsonNode payload) {
        if (payload == null || !payload.isObject()) {
            throw new IllegalArgumentException("Event payload must be an object");
        }
    }

    private void recordProcessed(UUID eventId, String eventType, UUID aggregateId) {
        if (alreadyProcessed(eventId)) return;
        processedEventRepository.save(ProcessedEvent.builder()
            .consumerGroup(CONSUMER_GROUP).eventId(eventId)
            .eventType(eventType).aggregateId(
                aggregateId == null ? null : aggregateId.toString())
            .processedAt(Instant.now()).build());
    }
}
