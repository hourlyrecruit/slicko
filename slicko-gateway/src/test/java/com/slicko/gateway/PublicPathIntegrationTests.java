package com.slicko.gateway;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PublicPathIntegrationTests {

    @LocalServerPort
    int port;
    WebTestClient client;

    @BeforeEach
    void setup() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void publicCatalogIsNot401() {
        client.get().uri("/api/v1/products").exchange()
                .expectStatus().value(v -> Assertions.assertTrue(v != 401 && v != 403));
    }

    @Test
    void publicWebhookIsNot401() {
        client.post().uri("/api/v1/webhooks/razorpay").exchange()
                .expectStatus().value(v -> Assertions.assertTrue(v != 401 && v != 403));
    }
}