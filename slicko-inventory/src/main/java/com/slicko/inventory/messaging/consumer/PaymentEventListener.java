
package com.slicko.inventory.messaging.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.slicko.inventory.messaging.event.PaymentEvent;
import com.slicko.inventory.service.ReservationService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentEventListener {

    private static final Logger log =
        LoggerFactory.getLogger(PaymentEventListener.class);

    private final ObjectMapper objectMapper;
    private final ReservationService reservationService;

    public PaymentEventListener(
        ObjectMapper objectMapper,
        ReservationService reservationService) {
        this.objectMapper = objectMapper;
        this.reservationService = reservationService;
    }

    @KafkaListener(
        topics = "${slicko.kafka.consumer.topics.payment:slicko.payment.payment.v1}",
        groupId = "${spring.kafka.consumer.group-id}"
    )
    public void consume(String message) {

        try {
            PaymentEvent event =
                objectMapper.readValue(message, PaymentEvent.class);

            if (event.orderId() == null || event.paymentStatus() == null) {
                log.warn("Invalid payment event received: {}", message);
                return;
            }

            String status = event.paymentStatus().toUpperCase();

            switch (status) {

                case "SUCCESS", "SUCCEEDED", "COMPLETED" -> {
                    reservationService.commitReservationsForOrder(event.orderId());

                    log.info(
                        "Inventory committed for paid order: {}",
                        event.orderId()
                    );
                }

                case "FAILED", "CANCELLED", "CANCELED" -> {
                    reservationService.releaseReservationsForOrder(
                        event.orderId(),
                        "Payment " + status.toLowerCase()
                    );

                    log.info(
                        "Inventory released for failed payment. Order ID: {}",
                        event.orderId()
                    );
                }

                default -> log.info(
                    "Payment status does not require inventory action: {}",
                    status
                );
            }

        } catch (Exception exception) {
            log.error("Failed to process payment event.", exception);
            throw new IllegalStateException(
                "Payment event processing failed.",
                exception
            );
        }
    }
}
