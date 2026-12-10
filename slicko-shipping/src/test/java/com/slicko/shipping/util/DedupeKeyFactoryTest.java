package com.slicko.shipping.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DedupeKeyFactoryTest {
    private final UUID id = UUID.fromString("f1e2d3c4-b5a6-4978-8a1b-2c3d4e5f6a7b");
    private final Instant ts = Instant.parse("2026-12-09T14:40:00Z");

    @Test void sameInputGivesSameKey() {
        assertThat(DedupeKeyFactory.forTracking(id, "IN_TRANSIT", ts, null))
                .isEqualTo(DedupeKeyFactory.forTracking(id, "IN_TRANSIT", ts, null));
    }

    @Test void differentCodeOrTimestampGivesDifferentKey() {
        String base = DedupeKeyFactory.forTracking(id, "IN_TRANSIT", ts, null);
        assertThat(DedupeKeyFactory.forTracking(id, "DELIVERED", ts, null)).isNotEqualTo(base);
        assertThat(DedupeKeyFactory.forTracking(id, "IN_TRANSIT", ts.plusSeconds(1), null)).isNotEqualTo(base);
    }

    @Test void suppliedKeyOverridesAndFitsColumn() {
        String k = DedupeKeyFactory.forTracking(id, "IN_TRANSIT", ts, "carrier-evt-1");
        assertThat(k).isNotEqualTo(DedupeKeyFactory.forTracking(id, "IN_TRANSIT", ts, null));
        assertThat(k).hasSize(64);                         // column is VARCHAR(140)
    }
}
