package com.slicko.order.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.client.InventoryClient;
import com.slicko.order.client.PaymentClient;
import com.slicko.order.entity.Order;
import com.slicko.order.entity.OutboxEvent;
import com.slicko.order.entity.SagaState;
import com.slicko.order.entity.SellerOrder;
import com.slicko.order.enums.OrderStatus;
import com.slicko.order.enums.OutboxStatus;
import com.slicko.order.enums.PaymentStatus;
import com.slicko.order.enums.SellerOrderStatus;
import com.slicko.order.exception.ResourceNotFoundException;
import com.slicko.order.repository.OrderRepository;
import com.slicko.order.repository.OutboxEventRepository;
import com.slicko.order.repository.SagaRepository;
import com.slicko.order.repository.SellerOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SagaOperationsImpl implements SagaOperations {
    private static final String ORDER_TOPIC = "slicko.order.order.v1";

    private final SagaRepository sagaRepository;
    private final OrderRepository orderRepository;
    private final SellerOrderRepository sellerOrderRepository;
    private final InventoryClient inventoryClient;
    private final PaymentClient paymentClient;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public void reserveInventory(UUID sagaId) {
        SagaState saga = saga(sagaId);
        Order order = order(saga);
        List<Map<String, Object>> lines = order.getItems().stream()
            .map(item -> Map.<String, Object>of(
                "sellerId", item.getSellerId(),
                "sku", item.getSku(),
                "quantity", item.getQuantity()))
            .toList();
        JsonNode response = inventoryClient.reserve(
            Map.of("orderId", order.getPublicId(), "ttlMinutes", 15, "lines", lines),
            sagaId.toString());
        JsonNode data = response == null ? null : response.path("data");
        if (data == null || data.isMissingNode() || !data.path("reservations").isArray()
            || data.path("reservations").isEmpty()) {
            throw new IllegalStateException("Inventory returned an invalid reservation response");
        }
        saga.setPayload(data.toString());
        saga.setUpdatedAt(Instant.now());
        sagaRepository.save(saga);
    }

    @Override
    @Transactional
    public void createPayment(UUID sagaId) {
        SagaState saga = saga(sagaId);
        Order order = order(saga);
        JsonNode response = paymentClient.createPayment(
            order.getPublicId(), order.getCustomerAuthUserId(), order.getGrandTotalPaise(), order.getCurrency(),
            "pay-" + order.getPublicId());
        JsonNode data = response == null ? null : response.path("data");
        if (data == null || data.isMissingNode()
            || data.path("amountPaise").asLong(-1L) != order.getGrandTotalPaise()
            || !order.getCurrency().equals(data.path("currency").asText())
            || data.path("gatewayOrderId").asText("").isBlank()
            || data.path("checkoutKey").asText("").isBlank()
            || data.path("paymentId").asText("").isBlank()) {
            throw new IllegalStateException("Payment returned an invalid payment response");
        }

        order.setPaymentId(UUID.fromString(data.path("paymentId").asText()));
        order.setPaymentStatus(PaymentStatus.CREATED);
        if (order.getStatus() == OrderStatus.INVENTORY_RESERVED) {
            order.setStatus(OrderStatus.PAYMENT_PENDING);
        }
        orderRepository.save(order);

        try {
            JsonNode reservations = objectMapper.readTree(saga.getPayload());
            var payload = objectMapper.createObjectNode();
            payload.set("reservations", reservations.path("reservations"));
            payload.set("expiresAt", reservations.path("expiresAt"));
            payload.set("payment", data);
            saga.setPayload(objectMapper.writeValueAsString(payload));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not persist checkout saga response", exception);
        }
        saga.setUpdatedAt(Instant.now());
        sagaRepository.save(saga);
    }

    @Override
    @Transactional
    public void releaseInventory(UUID sagaId) {
        SagaState saga = saga(sagaId);
        JsonNode payload;
        try {
            payload = objectMapper.readTree(saga.getPayload());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read checkout reservations", exception);
        }
        for (JsonNode reservation : payload.path("reservations")) {
            inventoryClient.release(
                UUID.fromString(reservation.path("reservationId").asText()),
                "CHECKOUT_COMPENSATION");
        }
    }

    @Override
    @Transactional
    public void markCheckoutFailed(UUID sagaId, String reason) {
        SagaState saga = saga(sagaId);
        Order order = order(saga);
        Instant now = Instant.now();
        for (SellerOrder sellerOrder : sellerOrderRepository.findByOrder_Id(order.getId())) {
            if (sellerOrder.getStatus() == SellerOrderStatus.CREATED) {
                sellerOrder.setStatus(SellerOrderStatus.CANCELLED);
                sellerOrder.setCancelledAt(now);
                sellerOrderRepository.save(sellerOrder);
            }
        }
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledAt(now);
        orderRepository.save(order);
        try {
            outboxEventRepository.save(OutboxEvent.builder()
                .aggregateType("ORDER")
                .aggregateId(order.getPublicId().toString())
                .eventType("ORDER_CANCELLED")
                .topic(ORDER_TOPIC)
                .payload(objectMapper.writeValueAsString(Map.of(
                    "orderId", order.getPublicId(),
                    "reasonCode", "CHECKOUT_COMPENSATED",
                    "reason", reason == null ? "Checkout failed" : reason)))
                .status(OutboxStatus.PENDING)
                .build());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not record checkout compensation event", exception);
        }
    }

    private SagaState saga(UUID sagaId) {
        return sagaRepository.findBySagaId(sagaId)
            .orElseThrow(() -> new ResourceNotFoundException("Checkout saga not found"));
    }

    private Order order(SagaState saga) {
        if (saga.getOrderId() == null) {
            throw new IllegalStateException("Checkout saga has no order");
        }
        return orderRepository.findByPublicId(saga.getOrderId())
            .orElseThrow(() -> new ResourceNotFoundException("Order not found for checkout saga"));
    }
}
