package com.slicko.payment.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.UpstreamUnavailableException;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.NotFoundException;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class OrderPaymentContextClient {
    private final RestClient client;
    private final ObjectMapper objectMapper;
    private final String callerService;
    private final String internalToken;

    public OrderPaymentContextClient(
        @Qualifier("orderServiceRestClient") RestClient orderServiceRestClient, ObjectMapper objectMapper,
        @Value("${spring.application.name:payment-service}") String callerService,
        @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken
    ) {
        this.callerService = callerService;
        this.client = orderServiceRestClient;
        this.objectMapper = objectMapper;
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    public PaymentContext get(UUID orderId) {
        try {
            String wireResponse = client.get().uri("/internal/v1/orders/{orderId}/payment-context", orderId)
                .headers(this::authorize)
                .retrieve().body(String.class);
            JsonNode response = wireResponse == null ? null : objectMapper.readTree(wireResponse);
            JsonNode data = response == null ? null : response.path("data");
            if (data == null || !data.isObject()) {
                throw new UpstreamUnavailableException("Order service returned an invalid payment context");
            }
            return new PaymentContext(
                UUID.fromString(data.path("orderId").asText()),
                UUID.fromString(data.path("customerAuthUserId").asText()),
                data.path("amountPaise").asLong(-1),
                data.path("currency").asText("")
            );
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 409) {
                throw new ConflictException("Order is not payable");
            }
            if (exception.getStatusCode().value() == 404) {
                throw new NotFoundException("Order not found");
            }
            if (exception.getStatusCode().is4xxClientError()) {
                throw new SlickoException(ErrorCode.FORBIDDEN, "Order payment context was rejected");
            }
            throw new UpstreamUnavailableException("Could not validate payment order context");
        } catch (JsonProcessingException exception) {
            throw new UpstreamUnavailableException("Order service returned invalid payment context JSON");
        } catch (RestClientException | IllegalArgumentException exception) {
            throw new UpstreamUnavailableException("Could not validate payment order context");
        }
    }

    private void authorize(HttpHeaders headers) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwt)) {
            throw new UpstreamUnavailableException("A verified user token is required to validate the order");
        }
        headers.setBearerAuth(jwt.getToken().getTokenValue());
        headers.set("X-Caller-Service", callerService);
        if (!internalToken.isBlank()) {
            headers.set("X-Internal-Service-Token", internalToken);
        }
    }

    public record PaymentContext(UUID orderId, UUID customerId, long amountPaise, String currency) {}
}
