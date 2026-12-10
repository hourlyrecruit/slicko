package com.slicko.order.scheduler;

import com.slicko.order.service.SagaRecoveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SagaRecoveryScheduler {

    private final SagaRecoveryService sagaRecoveryService;

    @Scheduled(
        fixedDelayString = "${slicko.order.saga.recovery-interval-ms:30000}"
    )
    public void recoverPendingSagas() {
        try {
            sagaRecoveryService.recoverPendingSagas();
        } catch (Exception exception) {
            log.error("Checkout saga recovery failed", exception);
        }
    }
}
