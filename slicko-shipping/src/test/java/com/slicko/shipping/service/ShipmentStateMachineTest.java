package com.slicko.shipping.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.slicko.shipping.enums.ShipmentStatus;
import com.slicko.shipping.exception.ShipmentStateException;
import org.junit.jupiter.api.Test;

class ShipmentStateMachineTest {
    private final ShipmentStateMachine sm = new ShipmentStateMachine();

    @Test void documentedForwardPathIsAllowed() {
        assertThat(sm.canTransition(ShipmentStatus.CREATED, ShipmentStatus.PICKED_UP)).isTrue();
        assertThat(sm.canTransition(ShipmentStatus.PICKED_UP, ShipmentStatus.IN_TRANSIT)).isTrue();
        assertThat(sm.canTransition(ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY)).isTrue();
        assertThat(sm.canTransition(ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERED)).isTrue();
        assertThat(sm.canTransition(ShipmentStatus.IN_TRANSIT, ShipmentStatus.DELIVERED)).isTrue();
        assertThat(sm.canTransition(ShipmentStatus.CREATED, ShipmentStatus.CANCELLED)).isTrue();
        assertThat(sm.canTransition(ShipmentStatus.FAILED_DELIVERY, ShipmentStatus.RETURN_TO_ORIGIN)).isTrue();
        assertThat(sm.canTransition(ShipmentStatus.FAILED_DELIVERY, ShipmentStatus.OUT_FOR_DELIVERY)).isTrue();
    }

    @Test void deliveryFromCreatedIsRejected() {
        assertThatThrownBy(() -> sm.assertTransition(ShipmentStatus.CREATED, ShipmentStatus.DELIVERED))
                .isInstanceOf(ShipmentStateException.class);
    }

    @Test void statusNeverRegresses() {
        assertThat(sm.canTransition(ShipmentStatus.IN_TRANSIT, ShipmentStatus.PICKED_UP)).isFalse();
        assertThat(sm.canTransition(ShipmentStatus.DELIVERED, ShipmentStatus.IN_TRANSIT)).isFalse();
        assertThat(sm.canTransition(ShipmentStatus.PICKED_UP, ShipmentStatus.CANCELLED)).isFalse();
    }

    @Test void terminalStates() {
        assertThat(sm.isTerminal(ShipmentStatus.DELIVERED)).isTrue();
        assertThat(sm.isTerminal(ShipmentStatus.CANCELLED)).isTrue();
        assertThat(sm.isTerminal(ShipmentStatus.RETURN_TO_ORIGIN)).isTrue();
        assertThat(sm.isTerminal(ShipmentStatus.CREATED)).isFalse();
    }
}
