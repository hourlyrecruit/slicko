package com.slicko.order.service;

import com.slicko.order.dto.request.CheckoutLineRequest;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class SellerGroupingService {

    public Map<UUID, List<CheckoutLineRequest>> groupBySeller(
        List<CheckoutLineRequest> lines
    ) {

        Map<UUID, List<CheckoutLineRequest>> grouped =
            new LinkedHashMap<>();

        for (CheckoutLineRequest line : lines) {

            UUID sellerId = line.sellerId();

            if (sellerId == null) {
                throw new IllegalArgumentException(
                    "Seller ID must be resolved before grouping"
                );
            }

            grouped.computeIfAbsent(
                sellerId,
                ignored -> new java.util.ArrayList<>()
            ).add(line);
        }

        return grouped;
    }
}
