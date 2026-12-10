package com.slicko.order.entity;

import com.slicko.order.enums.SagaStatus;
import com.slicko.order.enums.SagaStep;
import com.slicko.order.enums.SagaType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "saga_state")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SagaState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "saga_id", nullable = false, unique = true)
    private UUID sagaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "saga_type", nullable = false, length = 20)
    @Builder.Default
    private SagaType sagaType = SagaType.CHECKOUT;

    // Public order UUID, not the internal BIGINT ID.
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "customer_auth_user_id", nullable = false)
    private UUID customerAuthUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_step", nullable = false, length = 32)
    @Builder.Default
    private SagaStep currentStep = SagaStep.VALIDATED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private SagaStatus status = SagaStatus.IN_PROGRESS;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String payload;

    @Column(name = "last_error", columnDefinition = "text")
    private String lastError;

    @Column(nullable = false)
    @Builder.Default
    private Integer attempts = 0;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();

        if (sagaId == null) sagaId = UUID.randomUUID();
        if (startedAt == null) startedAt = now;
        if (updatedAt == null) updatedAt = now;
        if (version == null) version = 0L;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
