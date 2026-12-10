package com.slicko.order.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

@Component
public class PaymentClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;

    public PaymentClient(
        @Qualifier("paymentRestClient") RestClient restClient,
        InternalServiceHeaders headers
    ) {
        this.restClient = restClient;
        this.headers = headers;
    }

    public JsonNode createPayment(UUID orderId, long amountPaise, String currency, String idempotencyKey) {
        Object request = java.util.Map.of(
            "orderId", orderId,
            "amountPaise", amountPaise,
            "currency", currency
        );
        return restClient.post()
            .uri("/internal/v1/payments")
            .headers(httpHeaders -> {
                headers.apply(httpHeaders);
                httpHeaders.set("Idempotency-Key", idempotencyKey);
            })
            .body(request)
            .retrieve()
            .body(JsonNode.class);
    }
}
