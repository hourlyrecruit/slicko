package com.slicko.order.service;

import com.slicko.order.entity.*;
import com.slicko.order.enums.*;
import com.slicko.order.exception.InvalidTransitionException;
import com.slicko.order.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderStateMachine {
    private final OrderRepository orderRepository;
    private final SellerOrderRepository sellerOrderRepository;
    private final OrderStatusHistoryRepository orderHistoryRepository;
    private final SellerOrderStatusHistoryRepository sellerHistoryRepository;
    private final OutboxEventRepository outboxRepository;

    @Transactional
    public void confirmPayment(Order order, UUID actorId, String eventId) {
        if (order.getStatus() == OrderStatus.CONFIRMED
            || order.getStatus() == OrderStatus.PARTIALLY_FULFILLED
            || order.getStatus() == OrderStatus.COMPLETED) {
            return;
        }
        if (order.getStatus() != OrderStatus.PAYMENT_PENDING
            && order.getStatus() != OrderStatus.INVENTORY_RESERVED) {
            throw new InvalidTransitionException(
                "Payment cannot confirm an order in state " + order.getStatus());
        }
        Instant now = Instant.now();
        transitionParent(order, OrderStatus.CONFIRMED, "PAYMENT_CAPTURED",
            "Verified payment captured", actorId, HistorySource.SYSTEM);
        for (SellerOrder sellerOrder : sellerOrderRepository.findByOrder_Id(order.getId())) {
            if (sellerOrder.getStatus() == SellerOrderStatus.CREATED) {
                SellerOrderStatus from = sellerOrder.getStatus();
                sellerOrder.setStatus(SellerOrderStatus.CONFIRMED);
                sellerOrder.setConfirmedAt(now);
                sellerOrderRepository.save(sellerOrder);
                sellerHistoryRepository.save(SellerOrderStatusHistory.builder()
                    .sellerOrder(sellerOrder).order(order)
                    .fromStatus(from.name()).toStatus(SellerOrderStatus.CONFIRMED.name())
                    .source(HistorySource.SYSTEM).actorAuthUserId(actorId)
                    .correlationId(eventId).occurredAt(now).build());
                outboxRepository.save(outbox("SELLER_ORDER_CONFIRMED", order.getPublicId().toString(),
                    "{\"orderId\":\"" + order.getPublicId() + "\",\"sellerOrderId\":\""
                        + sellerOrder.getPublicId() + "\"}", "SELLER_ORDER_CONFIRMED"));
            }
        }
        outboxRepository.save(outbox("ORDER_CONFIRMED", order.getPublicId().toString(),
            "{\"orderId\":\"" + order.getPublicId() + "\",\"confirmedAt\":\"" + now + "\"}",
            "ORDER_CONFIRMED"));
    }

    @Transactional
    public void transitionSeller(SellerOrder sellerOrder, SellerOrderStatus target,
                                 HistorySource source, UUID actorId, String reason) {
        SellerOrderStatus from = sellerOrder.getStatus();
        boolean valid = switch (target) {
            case PROCESSING -> from == SellerOrderStatus.CONFIRMED;
            case PACKED -> from == SellerOrderStatus.PROCESSING;
            case SHIPPED -> from == SellerOrderStatus.PACKED;
            case OUT_FOR_DELIVERY -> from == SellerOrderStatus.SHIPPED;
            case DELIVERED -> from == SellerOrderStatus.OUT_FOR_DELIVERY
                || from == SellerOrderStatus.SHIPPED;
            default -> false;
        };
        if (!valid) {
            throw new InvalidTransitionException(
                "Invalid seller order transition: " + from + " -> " + target);
        }
        Instant now = Instant.now();
        sellerOrder.setStatus(target);
        if (target == SellerOrderStatus.SHIPPED) sellerOrder.setShippedAt(now);
        if (target == SellerOrderStatus.DELIVERED) sellerOrder.setDeliveredAt(now);
        sellerOrderRepository.save(sellerOrder);
        sellerHistoryRepository.save(SellerOrderStatusHistory.builder()
            .sellerOrder(sellerOrder).order(sellerOrder.getOrder())
            .fromStatus(from.name()).toStatus(target.name()).reason(reason)
            .source(source).actorAuthUserId(actorId).occurredAt(now).build());
        deriveParent(sellerOrder.getOrder());
        outboxRepository.save(outbox("SELLER_ORDER_STATUS_CHANGED",
            sellerOrder.getOrder().getPublicId().toString(),
            "{\"orderId\":\"" + sellerOrder.getOrder().getPublicId()
                + "\",\"sellerOrderId\":\"" + sellerOrder.getPublicId()
                + "\",\"fromStatus\":\"" + from + "\",\"toStatus\":\"" + target + "\"}",
            "SELLER_ORDER_STATUS_CHANGED"));
    }

    @Transactional
    public void cancelSellerBeforePacking(
        SellerOrder sellerOrder,
        HistorySource source,
        UUID actorId,
        String reason
    ) {
        SellerOrderStatus from = sellerOrder.getStatus();
        if (from != SellerOrderStatus.CONFIRMED
            && from != SellerOrderStatus.PROCESSING
            && from != SellerOrderStatus.CREATED) {
            throw new InvalidTransitionException("Seller order cannot be cancelled from " + from);
        }
        Instant now = Instant.now();
        sellerOrder.setStatus(SellerOrderStatus.CANCELLED);
        sellerOrder.setCancelledAt(now);
        sellerOrderRepository.save(sellerOrder);
        sellerHistoryRepository.save(SellerOrderStatusHistory.builder()
            .sellerOrder(sellerOrder)
            .order(sellerOrder.getOrder())
            .fromStatus(from.name())
            .toStatus(SellerOrderStatus.CANCELLED.name())
            .reason(reason)
            .source(source)
            .actorAuthUserId(actorId)
            .occurredAt(now)
            .build());
        deriveParent(sellerOrder.getOrder());
        outboxRepository.save(outbox(
            "ORDER_CANCELLED",
            sellerOrder.getOrder().getPublicId().toString(),
            "{\"orderId\":\"" + sellerOrder.getOrder().getPublicId()
                + "\",\"sellerOrderId\":\"" + sellerOrder.getPublicId()
                + "\",\"cancelledBy\":\"" + source
                + "\",\"reasonCode\":\"SELLER_CANCELLED\"}",
            "ORDER_CANCELLED"));
    }

    @Transactional
    public void deriveParent(Order order) {
        java.util.List<SellerOrder> sellers = sellerOrderRepository.findByOrder_Id(order.getId());
        if (sellers.isEmpty()) return;
        OrderStatus target;
        boolean allDelivered = sellers.stream().allMatch(s -> s.getStatus() == SellerOrderStatus.DELIVERED
            || s.getStatus() == SellerOrderStatus.RETURNED);
        boolean allCancelled = sellers.stream().allMatch(s -> s.getStatus() == SellerOrderStatus.CANCELLED);
        boolean anyRefund = sellers.stream().anyMatch(s -> s.getStatus() == SellerOrderStatus.REFUND_PENDING
            || s.getStatus() == SellerOrderStatus.REFUNDED);
        boolean anyFulfilled = sellers.stream().anyMatch(s -> s.getStatus() == SellerOrderStatus.SHIPPED
            || s.getStatus() == SellerOrderStatus.OUT_FOR_DELIVERY
            || s.getStatus() == SellerOrderStatus.DELIVERED);
        if (allDelivered) target = OrderStatus.COMPLETED;
        else if (allCancelled) target = OrderStatus.CANCELLED;
        else if (anyRefund) target = OrderStatus.REFUND_PENDING;
        else if (anyFulfilled && sellers.stream().anyMatch(s ->
            s.getStatus() != SellerOrderStatus.SHIPPED
                && s.getStatus() != SellerOrderStatus.OUT_FOR_DELIVERY
                && s.getStatus() != SellerOrderStatus.DELIVERED
                && s.getStatus() != SellerOrderStatus.RETURNED)) {
            target = OrderStatus.PARTIALLY_FULFILLED;
        } else {
            target = order.getStatus();
        }
        if (target != order.getStatus()) {
            transitionParent(order, target, null, "Derived from seller-order states",
                null, HistorySource.SYSTEM);
        }
    }

    private void transitionParent(Order order, OrderStatus target, String reasonCode,
                                  String reason, UUID actorId, HistorySource source) {
        OrderStatus from = order.getStatus();
        if (from == target) return;
        order.setStatus(target);
        if (target == OrderStatus.CONFIRMED) order.setConfirmedAt(Instant.now());
        if (target == OrderStatus.CANCELLED) order.setCancelledAt(Instant.now());
        if (target == OrderStatus.COMPLETED) order.setCompletedAt(Instant.now());
        orderRepository.save(order);
        orderHistoryRepository.save(OrderStatusHistory.builder()
            .order(order).fromStatus(from.name()).toStatus(target.name())
            .reasonCode(reasonCode).reason(reason).actorAuthUserId(actorId)
            .actorRole(source == HistorySource.SYSTEM ? null : source.name())
            .source(source).correlationId(UUID.randomUUID().toString())
            .occurredAt(Instant.now()).build());
    }

    private OutboxEvent outbox(String eventType, String aggregateId, String payload, String topicName) {
        return OutboxEvent.builder()
            .aggregateType("ORDER").aggregateId(aggregateId).eventType(eventType)
            .topic("slicko.order.order.v1").payload(payload)
            .status(OutboxStatus.PENDING).build();
    }
}
