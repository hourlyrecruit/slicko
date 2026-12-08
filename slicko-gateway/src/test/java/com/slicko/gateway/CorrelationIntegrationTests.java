package com.slicko.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CorrelationIntegrationTests {

    @LocalServerPort
    int port;

    WebTestClient client;

    @BeforeEach
    void setup() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void suppliedCorrelationIdIsPreserved() {
        String id = "abcdef12-3456-7890-abcd-ef1234567890";
        client.get().uri("/api/v1/products").header("X-Correlation-Id", id).exchange()
                .expectHeader().valueEquals("X-Correlation-Id", id);
    }

    @Test
    void generatedWhenAbsent() {
        client.get().uri("/api/v1/products").exchange()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().value("X-Correlation-Id", v -> assertThat(v).matches("^[0-9a-f-]{36}$"));
    }

    @Test
    void invalidCorrelationIdRegenerated() {
        client.get().uri("/api/v1/products").header("X-Correlation-Id", "bad").exchange()
                .expectHeader().value("X-Correlation-Id", v -> assertThat(v).isNotEqualTo("bad"));
    }
}