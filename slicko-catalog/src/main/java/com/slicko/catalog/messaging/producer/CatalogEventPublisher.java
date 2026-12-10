
package com.slicko.catalog.messaging.producer;

import com.slicko.catalog.messaging.event.CatalogEvent;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

@Component
public class CatalogEventPublisher {

    private static final String TOPIC = "slicko.catalog.product.v1";

    private final KafkaTemplate<String, CatalogEvent> kafkaTemplate;

    public CatalogEventPublisher(
        KafkaTemplate<String, CatalogEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public CompletableFuture<SendResult<String, CatalogEvent>> publish(
        CatalogEvent event) {

        if (event == null || event.productId() == null) {
            throw new IllegalArgumentException(
                "Catalog event and product ID cannot be null"
            );
        }

        String messageKey = event.productId().toString();

        return kafkaTemplate.send(TOPIC, messageKey, event);
    }
}
