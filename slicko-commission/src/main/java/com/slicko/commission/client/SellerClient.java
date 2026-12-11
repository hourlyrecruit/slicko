package com.slicko.commission.client;

import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.UpstreamUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.UUID;

/** Seller Service eligibility contract. Fails closed when the service cannot be reached. */
@Component
public class SellerClient {

    private final RestClient rest;
    private final ObjectMapper objectMapper;
    private final String internalToken;

    public SellerClient(@Value("${slicko.services.seller-url}") String baseUrl,
                        @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken,
                        ObjectMapper objectMapper) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.rest = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.objectMapper = objectMapper;
        this.internalToken = internalToken;
    }

    /** The sellerId that belongs to the logged-in user. Never taken from the request. */
    public UUID sellerIdFor(Jwt jwt) {
        JsonNode data = get("/internal/v1/sellers/by-user/{id}/eligibility", jwt.getSubject(), jwt);
        String sellerId = data.path("sellerId").asString("");
        if (sellerId.isBlank()) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "No seller account for this user");
        }
        return UUID.fromString(sellerId);
    }

    /** Suspended and deactivated sellers get no new settlement batches. */
    public void requireSettleable(UUID sellerId, Jwt jwt) {
        String status = get("/internal/v1/sellers/{id}/eligibility", sellerId, jwt).path("status").asString("");
        if (status.equals("SUSPENDED") || status.equals("DEACTIVATED")) {
            throw new SlickoException(ErrorCode.CONFLICT, "Seller is " + status + "; settlement is blocked");
        }
    }

    private JsonNode get(String path, Object id, Jwt jwt) {
        try {
            String body = rest.get().uri(path, id)
                .header("Authorization", "Bearer " + jwt.getTokenValue())
                .header("X-Caller-Service", "slicko-commission")
                .header("X-Internal-Service-Token", internalToken)
                .retrieve().body(String.class);
            return objectMapper.readTree(body).path("data");
        } catch (RestClientException ex) {
            throw new UpstreamUnavailableException("Seller service call failed: " + ex.getMessage());
        }
    }
}
