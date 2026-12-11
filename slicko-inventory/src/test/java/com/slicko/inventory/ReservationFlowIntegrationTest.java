package com.slicko.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.CorrelationIdFilter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Permanent regression test for the four manual reservation checks that were
 * previously proven by hand against the running stack:
 * <ul>
 *   <li>multi-seller reserve (one line per seller, UUID reservation ids, envelope),</li>
 *   <li>idempotent replay with the same {@code Idempotency-Key},</li>
 *   <li>compensation by order id (release-by-order, idempotent empty result), and</li>
 *   <li>insufficient-stock rollback (no partial reservation survives).</li>
 * </ul>
 *
 * It runs over HTTP through the real controller, security chain and JPA
 * against PostgreSQL + Kafka in Testcontainers, so Flyway applies the V2
 * UUID contract and Hibernate validates the real schema. The outbox relay is
 * slowed down so no event leaves the test database.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "INTERNAL_SERVICE_TOKEN=test-internal-token-0123456789abcdef",
        "slicko.inventory.outbox.poll-interval-ms=3600000",
        "slicko.inventory.outbox.retry-delay-seconds=3600"
})
@Testcontainers
class ReservationFlowIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("inventory_db");

    @Container
    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0"));

    private static final String SKU_A = "RES-IT-A-RED";
    private static final String SKU_B = "RES-IT-B-BLUE";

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

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mockMvc;

    private UUID sellerA;
    private UUID sellerB;

    @BeforeEach
    void setUp() {
        // The correlation filter is part of the real HTTP chain; MockMvc does
        // not run servlet filters unless they are added here.
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(new CorrelationIdFilter())
                .apply(springSecurity())
                .build();
        sellerA = UUID.randomUUID();
        sellerB = UUID.randomUUID();
        seedStock(sellerA, SKU_A, UUID.randomUUID(), 10);
        seedStock(sellerB, SKU_B, UUID.randomUUID(), 3);
    }

    @Test
    void multiSellerReserveReplayReleaseByOrderAndRollbackFollowTheContract() throws Exception {
        UUID orderId = UUID.randomUUID();
        String sagaId = "it-saga-" + orderId;
        String reserveBody = """
                {
                  "orderId": "%s",
                  "ttlMinutes": 15,
                  "lines": [
                    {"sellerId": "%s", "sku": "%s", "quantity": 2},
                    {"sellerId": "%s", "sku": "%s", "quantity": 1}
                  ]
                }""".formatted(orderId, sellerA, SKU_A, sellerB, SKU_B);

        // 1. Multi-seller reserve: 201, envelope, one RESERVED line per seller.
        MvcResult reserved = mockMvc.perform(post("/internal/v1/inventory/reservations")
                        .with(orderService())
                        .header("Idempotency-Key", sagaId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reserveBody))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.meta").exists())
                .andExpect(jsonPath("$.data.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.data.status").value("RESERVED"))
                .andExpect(jsonPath("$.data.expiresAt").exists())
                .andExpect(jsonPath("$.data.reservations.length()").value(2))
                .andExpect(jsonPath("$.data.reservations[0].sku").value(SKU_A))
                .andExpect(jsonPath("$.data.reservations[0].quantity").value(2))
                .andExpect(jsonPath("$.data.reservations[0].status").value("RESERVED"))
                .andExpect(jsonPath("$.data.reservations[1].sku").value(SKU_B))
                .andExpect(jsonPath("$.data.reservations[1].quantity").value(1))
                .andExpect(jsonPath("$.data.reservations[1].status").value("RESERVED"))
                .andReturn();

        List<String> firstIds = reservationIds(reserved);
        assertThat(firstIds).hasSize(2).doesNotHaveDuplicates()
                .allSatisfy(id -> assertThat(id).hasSize(36));
        assertThat(stockOf(SKU_A)).containsExactly(10, 2, 8);
        assertThat(stockOf(SKU_B)).containsExactly(3, 1, 2);

        // 2. Replay with the same Idempotency-Key returns the same lines, no double reserve.
        MvcResult replay = mockMvc.perform(post("/internal/v1/inventory/reservations")
                        .with(orderService())
                        .header("Idempotency-Key", sagaId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reserveBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.reservations.length()").value(2))
                .andReturn();
        assertThat(reservationIds(replay)).containsExactlyInAnyOrderElementsOf(firstIds);
        assertThat(stockOf(SKU_A)).containsExactly(10, 2, 8);
        assertThat(stockOf(SKU_B)).containsExactly(3, 1, 2);
        assertThat(reservationCount(orderId)).isEqualTo(2);

        // 3. Compensation by order id releases every active line, then is a no-op success.
        mockMvc.perform(post("/internal/v1/inventory/reservations/by-order/{orderId}/release", orderId)
                        .with(orderService())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"CHECKOUT_COMPENSATION\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.data.status").value("RELEASED"))
                .andExpect(jsonPath("$.data.reservations.length()").value(2))
                .andExpect(jsonPath("$.data.reservations[0].status").value("RELEASED"))
                .andExpect(jsonPath("$.data.reservations[1].status").value("RELEASED"));
        assertThat(stockOf(SKU_A)).containsExactly(10, 0, 10);
        assertThat(stockOf(SKU_B)).containsExactly(3, 0, 3);

        mockMvc.perform(post("/internal/v1/inventory/reservations/by-order/{orderId}/release", orderId)
                        .with(orderService())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"CHECKOUT_COMPENSATION\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NONE"))
                .andExpect(jsonPath("$.data.expiresAt").doesNotExist())
                .andExpect(jsonPath("$.data.reservations.length()").value(0));

        // 4. Insufficient stock on the second line rolls back the whole request.
        UUID failingOrderId = UUID.randomUUID();
        String failingBody = """
                {
                  "orderId": "%s",
                  "ttlMinutes": 15,
                  "lines": [
                    {"sellerId": "%s", "sku": "%s", "quantity": 1},
                    {"sellerId": "%s", "sku": "%s", "quantity": 99}
                  ]
                }""".formatted(failingOrderId, sellerA, SKU_A, sellerB, SKU_B);

        mockMvc.perform(post("/internal/v1/inventory/reservations")
                        .with(orderService())
                        .header("Idempotency-Key", "it-saga-" + failingOrderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(failingBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(stockOf(SKU_A)).containsExactly(10, 0, 10);
        assertThat(stockOf(SKU_B)).containsExactly(3, 0, 3);
        assertThat(reservationCount(failingOrderId)).isZero();

        mockMvc.perform(post("/internal/v1/inventory/reservations/by-order/{orderId}/release", failingOrderId)
                        .with(orderService())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"VERIFY_ROLLBACK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NONE"))
                .andExpect(jsonPath("$.data.reservations.length()").value(0));
    }

    // --- helpers --------------------------------------------------------------------------------

    private void seedStock(UUID sellerId, String sku, UUID productId, int quantity) {
        jdbc.update("""
                INSERT INTO inventory
                    (product_id, seller_id, sku, total_quantity, reserved_quantity,
                     available_quantity, low_stock_threshold, active, version)
                VALUES (?, ?, ?, ?, 0, ?, 0, true, 0)
                """, productId, sellerId, sku, quantity, quantity);
    }

    private List<Integer> stockOf(String sku) {
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT total_quantity, reserved_quantity, available_quantity "
                        + "FROM inventory WHERE sku = ? ORDER BY id",
                sku);
        return List.of(
                ((Number) row.get("total_quantity")).intValue(),
                ((Number) row.get("reserved_quantity")).intValue(),
                ((Number) row.get("available_quantity")).intValue());
    }

    private int reservationCount(UUID orderId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM inventory_reservations WHERE order_id = ?",
                Integer.class, orderId);
        return count == null ? 0 : count;
    }

    private List<String> reservationIds(MvcResult result) throws Exception {
        JsonNode reservations = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("reservations");
        List<String> ids = new java.util.ArrayList<>();
        for (JsonNode line : reservations) {
            ids.add(line.path("reservationId").asText());
        }
        return ids;
    }

    private static RequestPostProcessor orderService() {
        // Real internal-call proof, as the order service sends it: the shared
        // service token (test value above) plus the caller name. The mock JWT
        // below still sets the test security context; a real bearer JWT is
        // validated by the resource-server filter before this filter runs.
        return request -> {
            var processed = orderServiceJwt().postProcessRequest(request);
            processed.addHeader("X-Internal-Service-Token", "test-internal-token-0123456789abcdef");
            processed.addHeader("X-Caller-Service", "slicko-order");
            return processed;
        };
    }

    private static RequestPostProcessor orderServiceJwt() {
        return jwt().jwt(token -> token
                        .subject(UUID.randomUUID().toString())
                        .claim("roles", List.of("SYSTEM")))
                .authorities(new SimpleGrantedAuthority("ROLE_SYSTEM"));
    }
}
