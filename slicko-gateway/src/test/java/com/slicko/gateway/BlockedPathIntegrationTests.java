package com.slicko.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BlockedPathIntegrationTests {

    @LocalServerPort
    int port;
    WebTestClient client;

    @BeforeEach
    void setup() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void internalPathBlocked() {
        client.get().uri("/internal/v1/foo").exchange().expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
    }

    @Test
    void actuatorBlocked() {
        client.get().uri("/actuator/health").exchange().expectStatus().isNotFound();
    }

    @Test
    void unversionedApiBlocked() {
        client.get().uri("/api/foo").exchange().expectStatus().isNotFound();
    }

    @Test
    void nonRegisteredWebhookBlocked() {
        client.post().uri("/api/v1/webhooks/foo").exchange().expectStatus().isNotFound();
    }
}