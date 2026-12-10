package com.slicko.shipping.service;

import com.slicko.shipping.enums.ShipmentStatus;
import com.slicko.shipping.exception.ShipmentStateException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Status transition table (shipping-service.md s10.1 and F-SHP-05). Status never moves backwards.
 * FAILED_DELIVERY -> OUT_FOR_DELIVERY (re-attempt) is the documented Proposed loop.
 */
@Component
public class ShipmentStateMachine {
    private static final Map<ShipmentStatus, Set<ShipmentStatus>> ALLOWED = new EnumMap<>(ShipmentStatus.class);
    static {
        for (ShipmentStatus s : ShipmentStatus.values()) ALLOWED.put(s, EnumSet.noneOf(ShipmentStatus.class));
        ALLOWED.get(ShipmentStatus.CREATED).addAll(Set.of(ShipmentStatus.PICKED_UP, ShipmentStatus.CANCELLED));
        ALLOWED.get(ShipmentStatus.PICKED_UP).add(ShipmentStatus.IN_TRANSIT);
        ALLOWED.get(ShipmentStatus.IN_TRANSIT).addAll(Set.of(
                ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.FAILED_DELIVERY, ShipmentStatus.DELIVERED));
        ALLOWED.get(ShipmentStatus.OUT_FOR_DELIVERY).addAll(Set.of(ShipmentStatus.DELIVERED, ShipmentStatus.FAILED_DELIVERY));
        ALLOWED.get(ShipmentStatus.FAILED_DELIVERY).addAll(Set.of(ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.RETURN_TO_ORIGIN));
        // DELIVERED, RETURN_TO_ORIGIN, CANCELLED are terminal
    }

    public boolean canTransition(ShipmentStatus from, ShipmentStatus to) { return ALLOWED.get(from).contains(to); }

    public boolean isTerminal(ShipmentStatus s) { return ALLOWED.get(s).isEmpty(); }

    public void assertTransition(ShipmentStatus from, ShipmentStatus to) {
        if (!canTransition(from, to)) {
            throw new ShipmentStateException("Shipment cannot move from " + from + " to " + to);
        }
    }
}
