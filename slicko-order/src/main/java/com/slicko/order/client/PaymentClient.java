package com.slicko.order.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.beans.factory.annotation.Value;

@Component
public class PaymentClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;
    private final String internalToken;
    private final ObjectMapper objectMapper;

    public PaymentClient(
        @Qualifier("paymentRestClient") RestClient restClient,
        InternalServiceHeaders headers,
        @Value("${PAYMENT_INTERNAL_TOKEN:}") String internalToken,
        ObjectMapper objectMapper
    ) {
        this.restClient = restClient;
        this.headers = headers;
        this.internalToken = internalToken;
        this.objectMapper = objectMapper;
    }

    public JsonNode createPayment(
        UUID orderId, UUID customerAuthUserId, long amountPaise, String currency, String idempotencyKey
    ) {
        Object request = java.util.Map.of(
            "orderId", orderId,
            "amountPaise", amountPaise,
            "currency", currency,
            "customerAuthUserId", customerAuthUserId
        );
        String response = restClient.post()
            .uri("/internal/v1/payments")
            .headers(httpHeaders -> {
                headers.apply(httpHeaders);
                var authentication = SecurityContextHolder.getContext().getAuthentication();
                if (!(authentication instanceof JwtAuthenticationToken jwt)) {
                    throw new IllegalStateException("Authenticated customer token is required for payment creation");
                }
                httpHeaders.setBearerAuth(jwt.getToken().getTokenValue());
                httpHeaders.set("X-Internal-Service-Token", internalToken);
                httpHeaders.set("Idempotency-Key", idempotencyKey);
            })
            .body(request)
            .retrieve()
            .body(String.class);
        if (response == null) return null;
        try {
            return objectMapper.readTree(response);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Payment service returned invalid JSON", exception);
        }
    }
}
