package com.slicko.order.client;

import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class InternalServiceHeaders {

    public static final String CALLER_SERVICE = "order-service";

    public void apply(HttpHeaders headers) {

        String correlationId = MDC.get("correlationId");

        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }

        headers.set("X-Caller-Service", CALLER_SERVICE);
        headers.set("X-Correlation-Id", correlationId);
    }

    public void applyWithIdempotencyKey(
        HttpHeaders headers,
        String idempotencyKey
    ) {
        apply(headers);
        headers.set("Idempotency-Key", idempotencyKey);
    }
}
