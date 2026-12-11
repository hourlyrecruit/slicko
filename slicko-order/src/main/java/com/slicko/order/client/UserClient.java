package com.slicko.order.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Downstream client for customer addresses in the user service.
 *
 * <p>Responses are read as text and parsed with the shared {@link ObjectMapper},
 * the same pattern {@link PaymentClient} and {@link InventoryClient} use.
 * Reading {@code JsonNode.class} directly fails here because the WebMVC
 * Jackson 3 converter cannot construct the Jackson 2 {@code JsonNode} type.
 */
@Component
public class UserClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;
    private final ObjectMapper objectMapper;

    public UserClient(
        @Qualifier("userRestClient") RestClient restClient,
        InternalServiceHeaders headers,
        ObjectMapper objectMapper
    ) {
        this.restClient = restClient;
        this.headers = headers;
        this.objectMapper = objectMapper;
    }

    public JsonNode getAddress(UUID customerId, UUID addressId) {
        return parse(restClient.get()
            .uri("/internal/v1/users/{customerId}/addresses/{addressId}", customerId, addressId)
            .headers(headers::apply)
            .retrieve()
            .body(String.class));
    }

    private JsonNode parse(String response) {
        if (response == null) return null;
        try {
            return objectMapper.readTree(response);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("User service returned invalid JSON", exception);
        }
    }
}
