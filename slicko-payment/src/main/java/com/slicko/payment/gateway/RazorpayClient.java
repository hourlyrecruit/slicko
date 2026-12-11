package com.slicko.payment.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.slicko.common.error.UpstreamUnavailableException;
import com.slicko.payment.config.PaymentProperties;
import java.util.Map;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    prefix = "slicko.payment", name = "gateway-mode", havingValue = "razorpay", matchIfMissing = true)
public class RazorpayClient implements PaymentGatewayClient {
    private final RestClient client;
    private final PaymentProperties.Razorpay properties;
    private final ObjectMapper objectMapper;

    public RazorpayClient(
        @Qualifier("razorpayRestClient") RestClient razorpayRestClient,
        PaymentProperties properties,
        ObjectMapper objectMapper
    ) {
        this.client = razorpayRestClient;
        this.properties = properties.razorpay();
        this.objectMapper = objectMapper;
    }

    @Override
    public JsonNode createOrder(
        long amountPaise, String currency, String receipt, String idempotencyKey, Instant expiresAt
    ) {
        return execute(() -> client.post().uri("/v1/orders")
            .headers(this::authorize)
            .header("X-Idempotency-Key", idempotencyKey)
            .body(Map.of("amount", amountPaise, "currency", currency, "receipt", receipt,
                "expire_by", expiresAt.getEpochSecond()))
            .retrieve().body(String.class));
    }

    @Override
    public JsonNode getPayment(String paymentId) {
        return execute(() -> client.get().uri("/v1/payments/{paymentId}", paymentId)
            .headers(this::authorize).retrieve().body(String.class));
    }

    @Override
    public JsonNode refund(String paymentId, long amountPaise, String idempotencyKey, String reason) {
        return execute(() -> client.post().uri("/v1/payments/{paymentId}/refund", paymentId)
            .headers(this::authorize)
            .header("X-Idempotency-Key", idempotencyKey)
            .body(Map.of("amount", amountPaise, "notes", Map.of("reason", reason)))
            .retrieve().body(String.class));
    }

    private void authorize(HttpHeaders headers) {
        if (properties.keyId() == null || properties.keyId().isBlank()
            || properties.keySecret() == null || properties.keySecret().isBlank()) {
            throw new UpstreamUnavailableException("Payment gateway credentials are not configured");
        }
        headers.setBasicAuth(properties.keyId(), properties.keySecret());
    }

    private JsonNode execute(GatewayCall call) {
        try {
            String wireResponse = call.run();
            JsonNode response = wireResponse == null ? null : objectMapper.readTree(wireResponse);
            if (response == null || !response.isObject()) {
                throw new UpstreamUnavailableException("Payment gateway returned an invalid response");
            }
            return response;
        } catch (RestClientException exception) {
            throw new UpstreamUnavailableException("Payment gateway request failed");
        } catch (JsonProcessingException exception) {
            throw new UpstreamUnavailableException("Payment gateway returned invalid JSON");
        }
    }

    @FunctionalInterface
    private interface GatewayCall {
        String run();
    }
}
