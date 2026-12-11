package com.slicko.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.CorrelationIdFilter;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Seller stock create and lookup with the catalog product UUID: the frontend sends
 * the product id exactly as the catalog returns it, and the stock response carries
 * the same value. Runs over HTTP through the real controller, security chain and
 * JPA against PostgreSQL + Kafka in Testcontainers, so Flyway applies V1, V2 and
 * V3 and Hibernate validates the UUID column.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "INTERNAL_SERVICE_TOKEN=test-internal-token-0123456789abcdef",
        "slicko.inventory.outbox.poll-interval-ms=3600000",
        "slicko.inventory.outbox.retry-delay-seconds=3600"
})
@Testcontainers
class StockProductUuidIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("inventory_db");

    @Container
    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0"));

    private static final String SKU = "IT-UUID-STOCK-1";

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(new CorrelationIdFilter())
                .apply(springSecurity())
                .build();
    }

    @Test
    void createLookupAndAvailabilityUseCatalogProductUuid() throws Exception {
        UUID sellerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        String createBody = """
                {
                  "productId": "%s",
                  "sellerId": "%s",
                  "sku": "%s",
                  "initialQuantity": 25,
                  "lowStockThreshold": 5
                }""".formatted(productId, sellerId, SKU);

        MvcResult created = mockMvc.perform(post("/api/v1/inventory")
                        .with(sellerJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.sellerId").value(sellerId.toString()))
                .andExpect(jsonPath("$.sku").value(SKU))
                .andExpect(jsonPath("$.totalQuantity").value(25))
                .andExpect(jsonPath("$.availableQuantity").value(25))
                .andReturn();

        long inventoryId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("id").asLong();
        assertThat(inventoryId).isPositive();

        mockMvc.perform(get("/api/v1/inventory/product/{productId}/seller/{sellerId}",
                        productId, sellerId)
                        .with(sellerJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.sellerId").value(sellerId.toString()))
                .andExpect(jsonPath("$.availableQuantity").value(25));

        mockMvc.perform(get("/api/v1/inventory/availability")
                        .with(sellerJwt())
                        .param("productId", productId.toString())
                        .param("sellerId", sellerId.toString())
                        .param("quantity", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.sellerId").value(sellerId.toString()))
                .andExpect(jsonPath("$.availableQuantity").value(25))
                .andExpect(jsonPath("$.available").value(true));

        // The same UUIDs address the internal availability endpoint used by services.
        // A service call carries the internal token and caller name, as the order
        // service sends them (see ReservationFlowIntegrationTest).
        mockMvc.perform(get("/internal/v1/inventory/availability")
                        .with(orderService())
                        .param("productId", productId.toString())
                        .param("sellerId", sellerId.toString())
                        .param("quantity", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value(productId.toString()))
                .andExpect(jsonPath("$.data.available").value(true));

        // A random UUID that exists in no catalog returns 404, not a type error.
        mockMvc.perform(get("/api/v1/inventory/product/{productId}/seller/{sellerId}",
                        UUID.randomUUID(), sellerId)
                        .with(sellerJwt()))
                .andExpect(status().isNotFound());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor orderService() {
        return request -> {
            var processed = sellerJwt().postProcessRequest(request);
            processed.addHeader("X-Internal-Service-Token",
                "test-internal-token-0123456789abcdef");
            processed.addHeader("X-Caller-Service", "slicko-order");
            return processed;
        };
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor sellerJwt() {
        return jwt().jwt(token -> token
                        .subject(UUID.randomUUID().toString())
                        .claim("roles", List.of("SELLER")))
                .authorities(new SimpleGrantedAuthority("ROLE_SELLER"));
    }
}
