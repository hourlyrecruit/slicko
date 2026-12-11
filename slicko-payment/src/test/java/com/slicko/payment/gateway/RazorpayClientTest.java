package com.slicko.payment.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.slicko.payment.config.PaymentProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RazorpayClientTest {
    @Test
    void createsRazorpayOrderWithTheExactAmountAndIdempotencyKey() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://gateway.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        PaymentProperties properties = new PaymentProperties(
            new PaymentProperties.Razorpay("https://gateway.test", "key-id", "key-secret", "webhook-secret"),
            new PaymentProperties.OrderService("http://order.test"),
            new PaymentProperties.Outbox("slicko.payment.payment.v1", 1000),
            new PaymentProperties.Webhooks(1000),
            "razorpay"
        );
        RazorpayClient client = new RazorpayClient(builder.build(), properties, new ObjectMapper());

        server.expect(requestTo("https://gateway.test/v1/orders"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Basic a2V5LWlkOmtleS1zZWNyZXQ="))
            .andExpect(header("X-Idempotency-Key", "order-key-1"))
            .andExpect(content().json("""
                {"amount": 6250, "currency": "INR", "receipt": "order-1", "expire_by": 1790000000}
                """))
            .andRespond(withSuccess("""
                {"id":"order_123","amount":6250,"currency":"INR","status":"created"}
                """, org.springframework.http.MediaType.APPLICATION_JSON));

        var response = client.createOrder(6250, "INR", "order-1", "order-key-1",
            java.time.Instant.ofEpochSecond(1_790_000_000L));
        assertEquals("order_123", response.path("id").asText());
        server.verify();
    }
}
