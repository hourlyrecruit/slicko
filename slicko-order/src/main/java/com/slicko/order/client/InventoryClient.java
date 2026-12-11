package com.slicko.order.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Downstream client for the inventory reservation contract.
 *
 * <p>Responses are read as text and parsed with the shared {@link ObjectMapper},
 * the same pattern {@link PaymentClient} uses. Reading {@code JsonNode.class}
 * directly fails here because the WebMVC Jackson 3 converter cannot construct
 * the Jackson 2 {@code JsonNode} type, which would make every reserve fail.
 */
@Component
public class InventoryClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;
    private final ObjectMapper objectMapper;

    public InventoryClient(
        @Qualifier("inventoryRestClient") RestClient restClient,
        InternalServiceHeaders headers,
        ObjectMapper objectMapper
    ) {
        this.restClient = restClient;
        this.headers = headers;
        this.objectMapper = objectMapper;
    }

    public JsonNode reserve(Object request, String idempotencyKey) {
        return parse(restClient.post()
            .uri("/internal/v1/inventory/reservations")
            .headers(httpHeaders -> {
                headers.apply(httpHeaders);
                httpHeaders.set("Idempotency-Key", idempotencyKey);
            })
            .body(request)
            .retrieve()
            .body(String.class));
    }

    public JsonNode commit(UUID reservationId) {
        return parse(restClient.post()
            .uri("/internal/v1/inventory/reservations/{reservationId}/commit", reservationId)
            .headers(headers::apply)
            .retrieve()
            .body(String.class));
    }

    public JsonNode release(UUID reservationId, String reason) {
        return parse(restClient.post()
            .uri("/internal/v1/inventory/reservations/{reservationId}/release", reservationId)
            .headers(headers::apply)
            .body(Map.of("reason", reason))
            .retrieve()
            .body(String.class));
    }

    /**
     * Release every active reservation of the order. Used when the reserve response is lost
     * or cannot be parsed, so the order does not know the reservation ids. The call is
     * idempotent and returns an empty list when nothing is active.
     */
    public JsonNode releaseByOrder(UUID orderId, String reason) {
        return parse(restClient.post()
            .uri("/internal/v1/inventory/reservations/by-order/{orderId}/release", orderId)
            .headers(headers::apply)
            .body(Map.of("reason", reason))
            .retrieve()
            .body(String.class));
    }

    private JsonNode parse(String response) {
        if (response == null) return null;
        try {
            return objectMapper.readTree(response);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Inventory service returned invalid JSON", exception);
        }
    }
}
