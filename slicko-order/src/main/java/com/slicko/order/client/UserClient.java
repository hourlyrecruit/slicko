package com.slicko.order.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

@Component
public class UserClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;

    public UserClient(
        @Qualifier("userRestClient") RestClient restClient,
        InternalServiceHeaders headers
    ) {
        this.restClient = restClient;
        this.headers = headers;
    }

    public JsonNode getAddress(UUID customerId, UUID addressId) {
        return restClient.get()
            .uri("/internal/v1/users/{customerId}/addresses/{addressId}", customerId, addressId)
            .headers(headers::apply)
            .retrieve()
            .body(JsonNode.class);
    }
}
