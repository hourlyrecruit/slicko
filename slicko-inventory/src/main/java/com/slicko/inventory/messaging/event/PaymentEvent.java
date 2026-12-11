package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record PaymentEvent(

    String eventId,

    UUID orderId,

    String paymentStatus,

    String transactionId,

    LocalDateTime occurredAt

) {
}
