package com.slicko.notification.messaging.consumer;

import com.slicko.common.event.Topics;
import com.slicko.notification.service.EventNotificationService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/** Consumes slicko.auth.user.v1 and turns each mapped event into notifications (notification-service.md s7.1). */
@Component
public class IdentityEventListener {
    private final EventNotificationService notifications;

    public IdentityEventListener(EventNotificationService notifications) { this.notifications = notifications; }

    @KafkaListener(topics = Topics.AUTH)
    public void onMessage(ConsumerRecord<String, String> record, Acknowledgment ack) {
        notifications.process(record.value());   // throws on failure: retried, then DLT; the offset is committed only on success
        ack.acknowledge();
    }
}
