package com.slicko.order.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.ErrorCode;
import com.slicko.order.exception.OrderServiceException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Downstream client for seller checks in the seller service.
 *
 * <p>Responses are read as text and parsed with the shared {@link ObjectMapper},
 * the same pattern {@link PaymentClient} and {@link InventoryClient} use.
 * Reading {@code JsonNode.class} directly fails here because the WebMVC
 * Jackson 3 converter cannot construct the Jackson 2 {@code JsonNode} type.
 */
@Component
public class SellerClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;
    private final ObjectMapper objectMapper;

    public SellerClient(
        @Qualifier("sellerRestClient") RestClient restClient,
        InternalServiceHeaders headers,
        ObjectMapper objectMapper
    ) {
        this.restClient = restClient;
        this.headers = headers;
        this.objectMapper = objectMapper;
    }

    public JsonNode checkEligibility(Collection<UUID> sellerIds) {
        return parse(restClient.post()
            .uri("/internal/v1/sellers/eligibility/bulk")
            .headers(headers::apply)
            .body(Map.of("sellerIds", sellerIds))
            .retrieve()
            .body(String.class));
    }

    /**
     * Resolves the seller that belongs to the authenticated user.
     * The seller id is never taken from a request body or a JWT claim: the auth service does not
     * issue a sellerId claim, so the seller service is the source of truth.
     */
    public UUID sellerId(Jwt jwt) {
        JsonNode body;
        try {
            body = parse(restClient.get()
                .uri("/internal/v1/sellers/by-user/{id}/eligibility", jwt.getSubject())
                .headers(h -> {
                    headers.apply(h);
                    h.setBearerAuth(jwt.getTokenValue());
                })
                .retrieve()
                .body(String.class));
        } catch (RestClientException ex) {
            throw new OrderServiceException(ErrorCode.UPSTREAM_UNAVAILABLE,
                "Seller service is unavailable");
        }
        String sellerId = body == null ? "" : body.path("data").path("sellerId").asText("");
        if (sellerId.isBlank()) {
            throw new OrderServiceException(ErrorCode.FORBIDDEN, "No seller account for this user");
        }
        try {
            return UUID.fromString(sellerId);
        } catch (IllegalArgumentException ex) {
            throw new OrderServiceException(ErrorCode.FORBIDDEN, "Seller account is not valid");
        }
    }

    private JsonNode parse(String response) {
        if (response == null) return null;
        try {
            return objectMapper.readTree(response);
        } catch (JsonProcessingException exception) {
            // A malformed body is not a transport failure, but for sellerId()
            // the caller must not mistake it for a valid seller either.
            throw new IllegalStateException("Seller service returned invalid JSON", exception);
        }
    }
}
