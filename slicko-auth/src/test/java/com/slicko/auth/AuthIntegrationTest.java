package com.slicko.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestTemplate;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
class AuthIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("auth_db")
            .withUsername("postgres")
            .withPassword("postgres");

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0"));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
        r.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        r.add("server.port", () -> "28081");
        r.add("JWKS_URI", () -> "http://localhost:28081/.well-known/jwks.json");
        r.add("eureka.client.enabled", () -> "false");
        r.add("spring.cloud.discovery.enabled", () -> "false");
        r.add("outbox.relay.enabled", () -> "false");
    }

    @LocalServerPort
    int port = 28081;

    private String url(String path) { return "http://localhost:" + port + path; }

    private RestTemplate rest = new RestTemplate();
    {
        rest.setErrorHandler(new org.springframework.web.client.DefaultResponseErrorHandler() {
            @Override
            public boolean hasError(org.springframework.http.client.ClientHttpResponse response) {
                return false;
            }
        });
    }

    private HttpHeaders jsonHeaders() {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    @Test
    void register_login_refresh_rotate_reuse() {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> regBody = Map.of(
                "email", email,
                "password", "Str0ng!Passphrase1",
                "firstName", "Priya",
                "lastName", "Sharma"
        );
        ResponseEntity<Map> reg = rest.postForEntity(url("/api/v1/auth/register"), new HttpEntity<>(regBody, jsonHeaders()), Map.class);
        assertThat(reg.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map data = (Map) reg.getBody().get("data");
        assertThat(data.get("email")).isEqualTo(email);
        assertThat(data.get("roles")).isEqualTo(java.util.List.of("CUSTOMER"));
        String access = (String) data.get("accessToken");
        String refresh = (String) data.get("refreshToken");
        assertThat(access).isNotBlank();
        assertThat(refresh).isNotBlank();

        // login bad creds
        Map<String, Object> badLogin = Map.of("email", email, "password", "wrong");
        ResponseEntity<Map> bad = rest.postForEntity(url("/api/v1/auth/login"), new HttpEntity<>(badLogin, jsonHeaders()), Map.class);
        assertThat(bad.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // login good
        Map<String, Object> loginBody = Map.of("email", email, "password", "Str0ng!Passphrase1");
        ResponseEntity<Map> login = rest.postForEntity(url("/api/v1/auth/login"), new HttpEntity<>(loginBody, jsonHeaders()), Map.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String refresh2 = (String) ((Map) login.getBody().get("data")).get("refreshToken");

        // refresh rotation using refresh2
        Map<String, Object> refreshBody = Map.of("refreshToken", refresh2);
        ResponseEntity<Map> ref = rest.postForEntity(url("/api/v1/auth/refresh"), new HttpEntity<>(refreshBody, jsonHeaders()), Map.class);
        assertThat(ref.getStatusCode()).isEqualTo(HttpStatus.OK);
        String newRefresh = (String) ((Map) ref.getBody().get("data")).get("refreshToken");
        assertThat(newRefresh).isNotEqualTo(refresh2);

        // reuse old refresh2 -> 401
        ResponseEntity<Map> reuse = rest.postForEntity(url("/api/v1/auth/refresh"), new HttpEntity<>(refreshBody, jsonHeaders()), Map.class);
        assertThat(reuse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // after reuse, the successor newRefresh should also be revoked
        Map<String, Object> reuse2 = Map.of("refreshToken", newRefresh);
        ResponseEntity<Map> reuseSucc = rest.postForEntity(url("/api/v1/auth/refresh"), new HttpEntity<>(reuse2, jsonHeaders()), Map.class);
        assertThat(reuseSucc.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void lockout_after_five_failures() {
        String email = "lock-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> regBody = Map.of(
                "email", email,
                "password", "Str0ng!Passphrase1",
                "firstName", "Lock",
                "lastName", "User"
        );
        rest.postForEntity(url("/api/v1/auth/register"), new HttpEntity<>(regBody, jsonHeaders()), Map.class);

        for (int i = 0; i < 5; i++) {
            Map<String, Object> bad = Map.of("email", email, "password", "wrong" + i);
            rest.postForEntity(url("/api/v1/auth/login"), new HttpEntity<>(bad, jsonHeaders()), Map.class);
        }
        Map<String, Object> last = Map.of("email", email, "password", "Str0ng!Passphrase1");
        ResponseEntity<Map> resp = rest.postForEntity(url("/api/v1/auth/login"), new HttpEntity<>(last, jsonHeaders()), Map.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void forgot_password_no_enumeration_and_invalid_reset() {
        String email = "reset-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> regBody = Map.of(
                "email", email,
                "password", "Str0ng!Passphrase1",
                "firstName", "Reset",
                "lastName", "User"
        );
        rest.postForEntity(url("/api/v1/auth/register"), new HttpEntity<>(regBody, jsonHeaders()), Map.class);

        Map<String, Object> forgot = Map.of("email", email);
        ResponseEntity<Void> f = rest.postForEntity(url("/api/v1/auth/password/forgot"), new HttpEntity<>(forgot, jsonHeaders()), Void.class);
        assertThat(f.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        // unknown email also 202
        Map<String, Object> forgot2 = Map.of("email", "nope-" + UUID.randomUUID() + "@example.com");
        ResponseEntity<Void> f2 = rest.postForEntity(url("/api/v1/auth/password/forgot"), new HttpEntity<>(forgot2, jsonHeaders()), Void.class);
        assertThat(f2.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        // invalid reset token
        Map<String, Object> reset = Map.of("token", "not-a-token", "newPassword", "NewStr0ng!Pass1");
        ResponseEntity<Map> r = rest.postForEntity(url("/api/v1/auth/password/reset"), new HttpEntity<>(reset, jsonHeaders()), Map.class);
        assertThat(r.getStatusCode().is4xxClientError()).isTrue();
    }

    @Test
    void logout_revokes_refresh() {
        String email = "logout-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> regBody = Map.of(
                "email", email,
                "password", "Str0ng!Passphrase1",
                "firstName", "Lo",
                "lastName", "Out"
        );
        ResponseEntity<Map> reg = rest.postForEntity(url("/api/v1/auth/register"), new HttpEntity<>(regBody, jsonHeaders()), Map.class);
        String refresh = (String) ((Map) reg.getBody().get("data")).get("refreshToken");
        String access = (String) ((Map) reg.getBody().get("data")).get("accessToken");

        // logout
        Map<String, Object> lo = Map.of("refreshToken", refresh);
        HttpHeaders h = jsonHeaders();
        h.setBearerAuth(access);
        ResponseEntity<Void> l = rest.postForEntity(url("/api/v1/auth/logout"), new HttpEntity<>(lo, h), Void.class);
        assertThat(l.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // refresh now invalid
        Map<String, Object> rb = Map.of("refreshToken", refresh);
        ResponseEntity<Map> r = rest.postForEntity(url("/api/v1/auth/refresh"), new HttpEntity<>(rb, jsonHeaders()), Map.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
