
package com.slicko.inventory.service;

import com.slicko.inventory.entity.Inventory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class LowStockNotifier {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${slicko.kafka.topics.inventory:slicko.inventory.inventory.v1}")
    private String inventoryTopic;

    public LowStockNotifier(
        KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void checkAndNotify(Inventory inventory) {

        if (inventory == null || !Boolean.TRUE.equals(inventory.getActive())) {
            return;
        }

        if (inventory.getAvailableQuantity()
            > inventory.getLowStockThreshold()) {
            return;
        }

        Map<String, Object> event = new LinkedHashMap<>();

        event.put("eventType", "LOW_STOCK_THRESHOLD_REACHED");
        event.put("inventoryId", inventory.getId());
        event.put("productId", inventory.getProductId());
        event.put("sellerId", inventory.getSellerId());
        event.put("sku", inventory.getSku());
        event.put("availableQuantity", inventory.getAvailableQuantity());
        event.put("threshold", inventory.getLowStockThreshold());
        event.put("occurredAt", LocalDateTime.now());

        kafkaTemplate.send(
            inventoryTopic,
            String.valueOf(inventory.getId()),
            event
        );
    }
}
