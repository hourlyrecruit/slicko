
package com.slicko.catalog.messaging.consumer;

import com.slicko.catalog.messaging.event.SellerLifecycleEvent;
import com.slicko.catalog.service.SellerLifecycleService;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class SellerLifecycleListener {

    private final SellerLifecycleService sellerLifecycleService;

    public SellerLifecycleListener(
        SellerLifecycleService sellerLifecycleService) {
        this.sellerLifecycleService = sellerLifecycleService;
    }

    @KafkaListener(
        topics = "slicko.seller.seller.v1",
        groupId = "catalog-service"
    )
    public void consume(SellerLifecycleEvent event) {

        if (event == null || event.eventId() == null
            || event.sellerId() == null
            || event.eventType() == null) {
            throw new IllegalArgumentException(
                "Invalid seller lifecycle event"
            );
        }

        switch (event.eventType()) {

            case "SELLER_APPROVED" ->
                sellerLifecycleService.handleSellerApproved(event);

            case "SELLER_SUSPENDED", "SELLER_DEACTIVATED" ->
                sellerLifecycleService.handleSellerSuspended(event);

            case "SELLER_REINSTATED" ->
                sellerLifecycleService.handleSellerReinstated(event);

            default -> throw new IllegalArgumentException(
                "Unsupported seller event: " + event.eventType()
            );
        }
    }
}
