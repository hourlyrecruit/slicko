package com.slicko.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "slicko.outbox.relay-initial-delay-ms=3600000",
        "slicko.outbox.relay-interval-ms=3600000"
})
@Testcontainers
class AuthEmailFlowIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("auth_db");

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

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void forgotPasswordForExistingUserReturns202AndCreatesToken() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        register(email);

        mockMvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isAccepted());

        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM password_reset_tokens prt JOIN users u ON u.id = prt.user_id WHERE u.email = ?",
                Integer.class, email);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void forgotPasswordForUnknownEmailReturns202AndCreatesNoToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody-" + UUID.randomUUID() + "@example.com\"}"))
                .andExpect(status().isAccepted());

        Integer count = jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens", Integer.class);
        assertThat(count).isEqualTo(0);
    }

    @Test
    void resendVerificationForUnverifiedUserReturns204AndCreatesToken() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        String userId = register(email);

        mockMvc.perform(post("/api/v1/auth/verify/email/resend")
                        .with(jwt().jwt(t -> t.subject(userId))))
                .andExpect(status().isNoContent());

        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM verification_tokens WHERE user_id = ?::uuid",
                Integer.class, userId);
        assertThat(count).isEqualTo(1);
    }

    private String register(String email) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"password\":\"Password123!\",\"firstName\":\"Test\",\"lastName\":\"User\"}";
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.path("data").path("userId").asText();
    }
}
