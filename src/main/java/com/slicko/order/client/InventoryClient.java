package com.slicko.order.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;

@Component
public class InventoryClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;

    public InventoryClient(
        @Qualifier("inventoryRestClient") RestClient restClient,
        InternalServiceHeaders headers
    ) {
        this.restClient = restClient;
        this.headers = headers;
    }

    public JsonNode reserve(Object request, String idempotencyKey) {
        return restClient.post()
            .uri("/internal/v1/inventory/reservations")
            .headers(httpHeaders -> {
                headers.apply(httpHeaders);
                httpHeaders.set("Idempotency-Key", idempotencyKey);
            })
            .body(request)
            .retrieve()
            .body(JsonNode.class);
    }

    public JsonNode commit(UUID reservationId) {
        return restClient.post()
            .uri("/internal/v1/inventory/reservations/{reservationId}/commit", reservationId)
            .headers(headers::apply)
            .retrieve()
            .body(JsonNode.class);
    }

    public JsonNode release(UUID reservationId, String reason) {
        return restClient.post()
            .uri("/internal/v1/inventory/reservations/{reservationId}/release", reservationId)
            .headers(headers::apply)
            .body(Map.of("reason", reason))
            .retrieve()
            .body(JsonNode.class);
    }
}
