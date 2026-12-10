package com.slicko.order.service;

import com.slicko.order.entity.Order;
import com.slicko.order.enums.OrderStatus;
import com.slicko.order.exception.InvalidTransitionException;
import com.slicko.order.repository.OrderRepository;
import com.slicko.order.repository.OrderStatusHistoryRepository;
import com.slicko.order.repository.OutboxEventRepository;
import com.slicko.order.repository.SellerOrderRepository;
import com.slicko.order.repository.SellerOrderStatusHistoryRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class OrderStateMachineTest {
    private final OrderStateMachine stateMachine = new OrderStateMachine(
        mock(OrderRepository.class),
        mock(SellerOrderRepository.class),
        mock(OrderStatusHistoryRepository.class),
        mock(SellerOrderStatusHistoryRepository.class),
        mock(OutboxEventRepository.class));

    @Test
    void doesNotConfirmCancelledOrders() {
        Order order = Order.builder().status(OrderStatus.CANCELLED).build();

        assertThrows(InvalidTransitionException.class,
            () -> stateMachine.confirmPayment(order, null, "event-1"));
    }

    @Test
    void doesNotConfirmOrdersBeforeInventoryReservation() {
        Order order = Order.builder().status(OrderStatus.PENDING).build();

        assertThrows(InvalidTransitionException.class,
            () -> stateMachine.confirmPayment(order, null, "event-1"));
    }
}
