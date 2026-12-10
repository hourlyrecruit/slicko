package com.slicko.order.service;

import java.util.UUID;

public interface SagaOperations {

    void reserveInventory(UUID sagaId);

    void createPayment(UUID sagaId);

    void releaseInventory(UUID sagaId);

    void markCheckoutFailed(UUID sagaId, String reason);
}
