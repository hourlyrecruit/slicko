package com.slicko.order.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collection;
import java.util.Map;

@Component
public class SellerClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;

    public SellerClient(
        @Qualifier("sellerRestClient") RestClient restClient,
        InternalServiceHeaders headers
    ) {
        this.restClient = restClient;
        this.headers = headers;
    }

    public JsonNode checkEligibility(Collection<java.util.UUID> sellerIds) {
        return restClient.post()
            .uri("/internal/v1/sellers/eligibility/bulk")
            .headers(headers::apply)
            .body(Map.of("sellerIds", sellerIds))
            .retrieve()
            .body(JsonNode.class);
    }
}
