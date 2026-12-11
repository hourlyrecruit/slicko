
package com.slicko.inventory.messaging.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.slicko.inventory.messaging.event.OrderEvent;
import com.slicko.inventory.service.ReservationService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderEventListener {

    private static final Logger log =
        LoggerFactory.getLogger(OrderEventListener.class);

    private final ObjectMapper objectMapper;
    private final ReservationService reservationService;

    public OrderEventListener(
        ObjectMapper objectMapper,
        ReservationService reservationService) {
        this.objectMapper = objectMapper;
        this.reservationService = reservationService;
    }

    @KafkaListener(
        topics = "${slicko.kafka.consumer.topics.order:slicko.order.order.v1}",
        groupId = "${spring.kafka.consumer.group-id}"
    )
    public void consume(String message) {

        try {
            OrderEvent event =
                objectMapper.readValue(message, OrderEvent.class);

            if (event.orderId() == null || event.orderStatus() == null) {
                log.warn("Invalid order event received: {}", message);
                return;
            }

            String status = event.orderStatus().toUpperCase();

            if ("CANCELLED".equals(status)
                || "CANCELED".equals(status)) {

                reservationService.releaseReservationsForOrder(
                    event.orderId(),
                    "Order cancelled"
                );

                log.info(
                    "Inventory released for cancelled order: {}",
                    event.orderId()
                );
            }

        } catch (Exception exception) {
            log.error("Failed to process order event.", exception);
            throw new IllegalStateException(
                "Order event processing failed.",
                exception
            );
        }
    }
}
