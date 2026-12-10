package com.slicko.order.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

@Component
public class CatalogClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;

    public CatalogClient(
        @Qualifier("catalogRestClient") RestClient restClient,
        InternalServiceHeaders headers
    ) {
        this.restClient = restClient;
        this.headers = headers;
    }

    public JsonNode validateCheckout(Object request) {
        try {
            return restClient.post()
                .uri("/internal/v1/products/checkout-validation")
                .headers(headers::apply)
                .body(request)
                .retrieve()
                .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            throw exception;
        }
    }
}
