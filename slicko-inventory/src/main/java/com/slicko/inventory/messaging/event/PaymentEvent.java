
package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;

public record PaymentEvent(

    String eventId,

    Long orderId,

    String paymentStatus,

    String transactionId,

    LocalDateTime occurredAt

) {
}
