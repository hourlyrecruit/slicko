package com.slicko.order.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Downstream client for checkout validation in the catalog service.
 *
 * <p>Responses are read as text and parsed with the shared {@link ObjectMapper},
 * the same pattern {@link PaymentClient} and {@link InventoryClient} use.
 * Reading {@code JsonNode.class} directly fails here because the WebMVC
 * Jackson 3 converter cannot construct the Jackson 2 {@code JsonNode} type.
 */
@Component
public class CatalogClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;
    private final ObjectMapper objectMapper;

    public CatalogClient(
        @Qualifier("catalogRestClient") RestClient restClient,
        InternalServiceHeaders headers,
        ObjectMapper objectMapper
    ) {
        this.restClient = restClient;
        this.headers = headers;
        this.objectMapper = objectMapper;
    }

    public JsonNode validateCheckout(Object request) {
        return parse(restClient.post()
            .uri("/internal/v1/products/checkout-validation")
            .headers(headers::apply)
            .body(request)
            .retrieve()
            .body(String.class));
    }

    private JsonNode parse(String response) {
        if (response == null) return null;
        try {
            return objectMapper.readTree(response);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Catalog service returned invalid JSON", exception);
        }
    }
}
