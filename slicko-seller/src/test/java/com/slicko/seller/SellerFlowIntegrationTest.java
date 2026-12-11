package com.slicko.seller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.security.InternalServiceAuthenticationFilter;
import java.util.List;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * End-to-end tests of the core seller flows over HTTP, with a mocked JWT.
 * Runs against PostgreSQL in Testcontainers so Flyway and Hibernate validate the real schema.
 * Kafka is not started: the outbox row is the observable event contract here.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "slicko.outbox.relay-initial-delay-ms=3600000",
        "slicko.outbox.relay-interval-ms=3600000",
        "INTERNAL_SERVICE_TOKEN=test-internal-token-0123456789abcdef"
})
@Testcontainers
class SellerFlowIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("seller_db");

    private static final String APPLY_BODY = """
            {
              "businessName": "%s",
              "businessType": "INDIVIDUAL",
              "contactEmail": "seller@example.com",
              "contactPhone": "9876543210",
              "gstin": "29ABCDE1234F1Z5",
              "pan": "ABCDE1234F",
              "address": {"line1": "1 Main Road", "city": "Bengaluru", "state": "Karnataka",
                          "postalCode": "560001", "countryCode": "IN"},
              "documents": [{"documentType": "GST_CERTIFICATE", "storageKey": "docs/gst-%s.pdf",
                             "fileName": "gst.pdf", "contentType": "application/pdf", "sizeBytes": 2048}]
            }""";

    private static final String DOCUMENT_BODY = """
            {"documentType": "BANK_PROOF", "storageKey": "docs/bank.pdf", "fileName": "bank.pdf",
             "contentType": "application/pdf", "sizeBytes": 2048}""";

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private InternalServiceAuthenticationFilter internalCallerFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(internalCallerFilter)
                .apply(springSecurity())
                .build();
    }

    @Test
    void applyCreatesPendingSellerApplicationAndOutboxEvent() throws Exception {
        UUID userId = UUID.randomUUID();
        Submitted seller = apply(userId);

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("PENDING_APPROVAL");
        assertThat(eventsOf(seller.sellerId())).containsExactly("SELLER_APPLICATION_SUBMITTED");
        assertThat(historyTo(seller.sellerId())).containsExactly("PENDING_APPROVAL");

        mockMvc.perform(get("/api/v1/sellers/me").with(customer(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sellerId").value(seller.sellerId().toString()))
                .andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.data.latestApplication.status").value("PENDING_APPROVAL"));
    }

    @Test
    void secondApplicationWhilePendingIsRejected() throws Exception {
        UUID userId = UUID.randomUUID();
        Submitted seller = apply(userId);

        mockMvc.perform(post("/api/v1/sellers/apply").with(customer(userId))
                        .contentType(MediaType.APPLICATION_JSON).content(applyBody("Second Store")))
                .andExpect(status().isConflict());

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void withdrawMarksSellerRejectedAndAllowsReapply() throws Exception {
        UUID userId = UUID.randomUUID();
        Submitted seller = apply(userId);

        mockMvc.perform(post("/api/v1/sellers/me/application/withdraw").with(customer(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("WITHDRAWN"));

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("REJECTED");
        assertThat(historyTo(seller.sellerId())).containsExactly("PENDING_APPROVAL", "REJECTED");

        mockMvc.perform(post("/api/v1/sellers/apply").with(customer(userId))
                        .contentType(MediaType.APPLICATION_JSON).content(applyBody("Corrected Store")))
                .andExpect(status().isCreated());

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void rejectClosesApplicationAndPublishesEvent() throws Exception {
        Submitted seller = apply(UUID.randomUUID());
        UUID admin = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/admin/sellers/{id}/reject", seller.sellerId()).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reasonCode\":\"OTHER\",\"reason\":\"no\"}"))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/v1/admin/sellers/{id}/reject", seller.sellerId()).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reasonCode\":\"DOCUMENTS_INVALID\",\"reason\":\"GST certificate is not readable\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("REJECTED");
        assertThat(eventsOf(seller.sellerId())).containsExactly("SELLER_APPLICATION_SUBMITTED", "SELLER_REJECTED");
        assertThat(applicationStatus(seller.sellerId())).isEqualTo("REJECTED");
    }

    @Test
    void approveMakesSellerEligibleAndRepeatsIdempotently() throws Exception {
        Submitted seller = apply(UUID.randomUUID());
        UUID admin = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/admin/sellers/{id}/approve", seller.sellerId()).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Looks good\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.approvedBy").value(admin.toString()));

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("APPROVED");
        assertThat(eventsOf(seller.sellerId())).containsExactly("SELLER_APPLICATION_SUBMITTED", "SELLER_APPROVED");

        mockMvc.perform(post("/api/v1/admin/sellers/{id}/approve", seller.sellerId()).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Again\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        assertThat(eventsOf(seller.sellerId())).containsExactly("SELLER_APPLICATION_SUBMITTED", "SELLER_APPROVED");
    }

    @Test
    void reviewerCannotApproveOwnApplication() throws Exception {
        UUID userId = UUID.randomUUID();
        Submitted seller = apply(userId);

        mockMvc.perform(post("/api/v1/admin/sellers/{id}/approve", seller.sellerId()).with(admin(userId)))
                .andExpect(status().isForbidden());

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void suspendAndReinstateChangeEligibility() throws Exception {
        Submitted seller = apply(UUID.randomUUID());
        UUID admin = UUID.randomUUID();
        approve(seller.sellerId(), admin);

        mockMvc.perform(post("/api/v1/admin/sellers/{id}/suspend", seller.sellerId()).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reasonCode\":\"POLICY_VIOLATION\",\"reason\":\"Policy breach\",\"blockFulfilment\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"));

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("SUSPENDED");
        assertThat(jdbc.queryForObject("SELECT suspension_reason_code FROM sellers WHERE public_id = ?",
                String.class, seller.sellerId())).isEqualTo("POLICY_VIOLATION");

        mockMvc.perform(get("/internal/v1/sellers/{id}/eligibility", seller.sellerId())
                        .header("X-Caller-Service", "slicko-order").header("X-Internal-Service-Token", "test-internal-token-0123456789abcdef").with(customer(seller.userId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligible").value(false))
                .andExpect(jsonPath("$.data.reasons[0]").value("SELLER_SUSPENDED"));

        mockMvc.perform(post("/api/v1/admin/sellers/{id}/reinstate", seller.sellerId()).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Appeal upheld\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        assertThat(sellerStatus(seller.sellerId())).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("SELECT suspended_at FROM sellers WHERE public_id = ?",
                Object.class, seller.sellerId())).isNull();
        assertThat(eventsOf(seller.sellerId()))
                .containsExactly("SELLER_APPLICATION_SUBMITTED", "SELLER_APPROVED",
                        "SELLER_SUSPENDED", "SELLER_REINSTATED");
    }

    @Test
    void documentUploadAndAdminReview() throws Exception {
        Submitted seller = apply(UUID.randomUUID());
        UUID admin = UUID.randomUUID();

        MvcResult added = mockMvc.perform(post("/api/v1/sellers/me/documents").with(customer(seller.userId()))
                        .contentType(MediaType.APPLICATION_JSON).content(DOCUMENT_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        String documentId = read(added, "data", "documentId");

        mockMvc.perform(put("/api/v1/admin/sellers/{sellerId}/documents/{documentId}/review",
                        seller.sellerId(), documentId).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(put("/api/v1/admin/sellers/{sellerId}/documents/{documentId}/review",
                        seller.sellerId(), documentId).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VERIFIED"));

        mockMvc.perform(delete("/api/v1/sellers/me/documents/{documentId}", documentId)
                        .with(customer(seller.userId())))
                .andExpect(status().isConflict());
    }

    @Test
    void eligibilityContractAnswersBySellerAndByUser() throws Exception {
        Submitted seller = apply(UUID.randomUUID());
        UUID admin = UUID.randomUUID();
        approve(seller.sellerId(), admin);

        mockMvc.perform(get("/internal/v1/sellers/{id}/eligibility", seller.sellerId())
                        .header("X-Caller-Service", "slicko-order").header("X-Internal-Service-Token", "test-internal-token-0123456789abcdef").with(customer(seller.userId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligible").value(true))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        mockMvc.perform(get("/internal/v1/sellers/{id}/eligibility", seller.sellerId())
                        .with(customer(seller.userId())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        mockMvc.perform(get("/internal/v1/sellers/by-user/{id}/eligibility", UUID.randomUUID())
                        .header("X-Caller-Service", "slicko-order").header("X-Internal-Service-Token", "test-internal-token-0123456789abcdef").with(customer(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NONE"))
                .andExpect(jsonPath("$.data.eligible").value(false));

        mockMvc.perform(post("/internal/v1/sellers/eligibility/bulk")
                        .header("X-Caller-Service", "slicko-order").header("X-Internal-Service-Token", "test-internal-token-0123456789abcdef").with(customer(seller.userId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sellerIds\":[\"" + seller.sellerId() + "\",\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].eligible").value(true))
                .andExpect(jsonPath("$.data[1].status").value("NONE"));
    }

    // --- helpers -----------------------------------------------------------------------------

    private record Submitted(UUID userId, UUID sellerId) { }

    private Submitted apply(UUID userId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/sellers/apply").with(customer(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(applyBody("Store " + userId.toString().substring(0, 8))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"))
                .andReturn();
        return new Submitted(userId, UUID.fromString(read(result, "data", "sellerId")));
    }

    private void approve(UUID sellerId, UUID admin) throws Exception {
        mockMvc.perform(post("/api/v1/admin/sellers/{id}/approve", sellerId).with(admin(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Verified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    private static String applyBody(String businessName) {
        return APPLY_BODY.formatted(businessName, businessName.replace(' ', '-'));
    }

    private static RequestPostProcessor customer(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()).claim("roles", List.of("CUSTOMER")));
    }

    private static RequestPostProcessor admin(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()).claim("roles", List.of("ADMIN")))
                .authorities(new SimpleGrantedAuthority("seller.approve"),
                        new SimpleGrantedAuthority("seller.review"));
    }

    private String read(MvcResult result, String... path) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        for (String segment : path) {
            node = node.path(segment);
        }
        return node.asText();
    }

    private String sellerStatus(UUID sellerId) {
        return jdbc.queryForObject("SELECT status FROM sellers WHERE public_id = ?", String.class, sellerId);
    }

    private String applicationStatus(UUID sellerId) {
        return jdbc.queryForObject("""
                SELECT a.status FROM seller_applications a
                JOIN sellers s ON s.id = a.seller_id
                WHERE s.public_id = ? ORDER BY a.submitted_at DESC LIMIT 1""", String.class, sellerId);
    }

    private List<String> eventsOf(UUID sellerId) {
        return jdbc.queryForList(
                "SELECT event_type FROM outbox_events WHERE aggregate_id = ? ORDER BY created_at",
                String.class, sellerId.toString());
    }

    private List<String> historyTo(UUID sellerId) {
        return jdbc.queryForList("""
                SELECT h.to_status FROM seller_status_history h
                JOIN sellers s ON s.id = h.seller_id
                WHERE s.public_id = ? ORDER BY h.occurred_at""", String.class, sellerId);
    }
}
