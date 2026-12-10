
package com.slicko.inventory.messaging.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.messaging.event.SellerLifecycleEvent;
import com.slicko.inventory.repository.InventoryRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class SellerLifecycleListener {

    private static final Logger log =
        LoggerFactory.getLogger(SellerLifecycleListener.class);

    private final ObjectMapper objectMapper;
    private final InventoryRepository inventoryRepository;

    public SellerLifecycleListener(
        ObjectMapper objectMapper,
        InventoryRepository inventoryRepository) {
        this.objectMapper = objectMapper;
        this.inventoryRepository = inventoryRepository;
    }

    @KafkaListener(
        topics = "${slicko.kafka.consumer.topics.seller:slicko.seller.seller.v1}",
        groupId = "${spring.kafka.consumer.group-id}"
    )
    @Transactional
    public void consume(String message) {

        try {
            SellerLifecycleEvent event =
                objectMapper.readValue(
                    message,
                    SellerLifecycleEvent.class
                );

            if (event.sellerId() == null || event.active() == null) {
                log.warn("Invalid seller lifecycle event: {}", message);
                return;
            }

            List<Inventory> inventories =
                inventoryRepository.findAllBySellerId(event.sellerId());

            for (Inventory inventory : inventories) {
                inventory.setActive(event.active());
            }

            inventoryRepository.saveAll(inventories);

            log.info(
                "Seller lifecycle event processed. Seller ID: {}, Active: {}",
                event.sellerId(),
                event.active()
            );

        } catch (Exception exception) {
            log.error("Failed to process seller lifecycle event.", exception);
            throw new IllegalStateException(
                "Seller lifecycle event processing failed.",
                exception
            );
        }
    }
}
