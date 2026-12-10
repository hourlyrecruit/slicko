package com.slicko.commission.messaging.consumer;

import com.slicko.common.event.Topics;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/** Order, shipping and payment events. Acknowledged only after the handler's transaction commits. */
@Component
public class CommissionEventListener {

    private final CommissionEventHandler handler;

    public CommissionEventListener(CommissionEventHandler handler) {
        this.handler = handler;
    }

    @KafkaListener(topics = {Topics.ORDER, Topics.SHIPPING, Topics.PAYMENT}, groupId = "commission-service")
    public void onEvent(ConsumerRecord<String, String> record, Acknowledgment ack) {
        handler.handle(record.value());
        ack.acknowledge();
    }
}
