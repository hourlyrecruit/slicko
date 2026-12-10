
package com.slicko.inventory.messaging.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.messaging.event.ProductEvent;
import com.slicko.inventory.repository.InventoryRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class ProductEventListener {

    private static final Logger log =
        LoggerFactory.getLogger(ProductEventListener.class);

    private final ObjectMapper objectMapper;
    private final InventoryRepository inventoryRepository;

    public ProductEventListener(
        ObjectMapper objectMapper,
        InventoryRepository inventoryRepository) {
        this.objectMapper = objectMapper;
        this.inventoryRepository = inventoryRepository;
    }

    @KafkaListener(
        topics = "${slicko.kafka.consumer.topics.product:slicko.catalog.product.v1}",
        groupId = "${spring.kafka.consumer.group-id}"
    )
    @Transactional
    public void consume(String message) {

        try {
            ProductEvent event =
                objectMapper.readValue(message, ProductEvent.class);

            if (event.productId() == null || event.active() == null) {
                log.warn("Invalid product event received: {}", message);
                return;
            }

            List<Inventory> inventories =
                inventoryRepository.findAllByProductId(event.productId());

            for (Inventory inventory : inventories) {
                inventory.setActive(event.active());
            }

            inventoryRepository.saveAll(inventories);

            log.info(
                "Product event processed. Product ID: {}, Active: {}",
                event.productId(),
                event.active()
            );

        } catch (Exception exception) {
            log.error("Failed to process product event.", exception);
            throw new IllegalStateException(
                "Product event processing failed.",
                exception
            );
        }
    }
}
