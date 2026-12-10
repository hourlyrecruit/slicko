package com.slicko.order.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class SagaRecoveryService {

    private final SagaOrchestrator sagaOrchestrator;

    public void recoverPendingSagas() {
        log.info("Starting checkout saga recovery");
        sagaOrchestrator.recoverPendingSagas();
        log.info("Checkout saga recovery completed");
    }
}
