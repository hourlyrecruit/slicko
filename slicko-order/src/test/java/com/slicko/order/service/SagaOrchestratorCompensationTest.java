package com.slicko.order.service;

import com.slicko.order.entity.SagaState;
import com.slicko.order.enums.SagaStatus;
import com.slicko.order.enums.SagaStep;
import com.slicko.order.repository.SagaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression test for the compensation retry fix in {@link SagaOrchestrator}.
 * A saga that stopped in COMPENSATING must be picked up by recovery, and a
 * retried compensation must release the inventory again (by order id, which
 * is idempotent) instead of skipping the release because the step has
 * already moved to COMPENSATING.
 */
class SagaOrchestratorCompensationTest {

    private UUID sagaId;
    private SagaState saga;
    private SagaRepository sagaRepository;
    private SagaOperations sagaOperations;
    private SagaOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        sagaId = UUID.randomUUID();
        saga = SagaState.builder()
                .sagaId(sagaId)
                .orderId(UUID.randomUUID())
                .customerAuthUserId(UUID.randomUUID())
                .currentStep(SagaStep.INVENTORY_RESERVED)
                .status(SagaStatus.IN_PROGRESS)
                .attempts(0)
                .startedAt(Instant.now())
                .updatedAt(Instant.now())
                .version(0L)
                .build();

        sagaRepository = mock(SagaRepository.class);
        when(sagaRepository.findBySagaId(sagaId)).thenReturn(Optional.of(saga));
        when(sagaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        sagaOperations = mock(SagaOperations.class);
        orchestrator = new SagaOrchestrator(sagaRepository, sagaOperations);
    }

    @Test
    void compensateFromReservedStepReleasesInventory() {
        orchestrator.compensate(sagaId, "payment failed");

        verify(sagaOperations).releaseInventory(sagaId);
        verify(sagaOperations).markCheckoutFailed(sagaId, "payment failed");
        assertThat(saga.getCurrentStep()).isEqualTo(SagaStep.COMPENSATED);
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
    }

    @Test
    void retriedCompensationFromCompensatingStepReleasesInventoryAgain() {
        // Simulate a first compensation that failed after the step was
        // persisted as COMPENSATING: the release never ran.
        saga.setCurrentStep(SagaStep.COMPENSATING);
        saga.setStatus(SagaStatus.COMPENSATING);
        saga.setLastError("payment failed");

        orchestrator.compensate(sagaId, "payment failed");

        verify(sagaOperations).releaseInventory(sagaId);
        assertThat(saga.getCurrentStep()).isEqualTo(SagaStep.COMPENSATED);
    }

    @Test
    void recoveryIncludesCompensatingSagasAndRetriesTheirCompensation() {
        saga.setCurrentStep(SagaStep.COMPENSATING);
        saga.setStatus(SagaStatus.COMPENSATING);
        saga.setLastError("inventory timed out");
        saga.setAttempts(0);
        // Recovery only picks up sagas that are not in flight in a live checkout.
        saga.setUpdatedAt(Instant.now().minusSeconds(600));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SagaStatus>> statuses =
                ArgumentCaptor.forClass(List.class);
        when(sagaRepository.findByStatusInOrderByUpdatedAtAsc(any()))
                .thenReturn(List.of(saga));

        orchestrator.recoverPendingSagas();

        verify(sagaRepository).findByStatusInOrderByUpdatedAtAsc(statuses.capture());
        assertThat(statuses.getValue()).contains(SagaStatus.COMPENSATING);
        verify(sagaOperations).releaseInventory(sagaId);
        verify(sagaOperations).markCheckoutFailed(sagaId, "inventory timed out");
        assertThat(saga.getCurrentStep()).isEqualTo(SagaStep.COMPENSATED);
    }
}
