package com.slicko.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.service.ProfileService;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestTemplate;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import com.sun.net.httpserver.HttpServer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
class UserIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("user_db")
            .withUsername("postgres")
            .withPassword("postgres")
            .withStartupTimeout(java.time.Duration.ofMinutes(3));

    // no Kafka needed for HTTP flows

    static RSAKey rsaKey;
    static int jwksPort;
    static HttpServer jwksServer;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        try {
            rsaKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
            jwksServer = HttpServer.create(new InetSocketAddress(0), 0);
            jwksServer.createContext("/.well-known/jwks.json", ex -> {
                String body = new tools.jackson.databind.ObjectMapper().writeValueAsString(new JWKSet(rsaKey.toPublicJWK()).toJSONObject());
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, bytes.length);
                ex.getResponseBody().write(bytes);
                ex.close();
            });
            jwksServer.start();
            jwksPort = jwksServer.getAddress().getPort();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
        // kafka not used
        r.add("server.port", () -> "28082");
        r.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> "http://localhost:" + jwksPort + "/.well-known/jwks.json");
        r.add("INTERNAL_SERVICE_TOKEN", () -> "test-internal-token-0123456789abcdef");
        r.add("eureka.client.enabled", () -> "false");
        r.add("spring.cloud.discovery.enabled", () -> "false");
        r.add("outbox.relay.enabled", () -> "false");
    }

    @LocalServerPort
    int port = 28082;

    @Autowired
    ProfileService profileService;


    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private final RestTemplate rest;
    {
        org.springframework.http.client.HttpComponentsClientHttpRequestFactory factory =
                new org.springframework.http.client.HttpComponentsClientHttpRequestFactory();
        rest = new RestTemplate(factory);
        rest.setErrorHandler(new org.springframework.web.client.DefaultResponseErrorHandler() {
            @Override
            public boolean hasError(org.springframework.http.client.ClientHttpResponse response) {
                return false;
            }
        });
    }

    private HttpHeaders jsonHeaders(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) h.setBearerAuth(token);
        return h;
    }

    private HttpHeaders internalHeaders(String token) {
        HttpHeaders h = jsonHeaders(token);
        h.set("X-Caller-Service", "slicko-order");
        h.set("X-Internal-Service-Token", "test-internal-token-0123456789abcdef");
        return h;
    }

    private String mintToken(UUID subject, List<String> permissions) {
        try {
            RSASSASigner signer = new RSASSASigner(rsaKey.toPrivateKey());
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .subject(subject.toString())
                    .claim("roles", List.of("CUSTOMER"))
                    .claim("permissions", permissions)
                    .issueTime(new Date())
                    .expirationTime(new Date(System.currentTimeMillis() + 3600_000))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).build(), claims);
            jwt.sign(signer);
            return jwt.serialize();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void awaitProfile(UUID authUserId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try {
                profileService.getOwn(authUserId);
                return;
            } catch (Exception ignored) {
                sleep(200);
            }
        }
        throw new AssertionError("profile not created for " + authUserId);
    }

    private void awaitEmailVerified(UUID authUserId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try {
                if (profileService.getOwn(authUserId).isEmailVerified()) return;
            } catch (Exception ignored) {
            }
            sleep(200);
        }
        throw new AssertionError("email not verified for " + authUserId);
    }

    @Test
    void profileReadAndUpdate() {
        UUID authUserId = UUID.randomUUID();
        String email = "profile-" + UUID.randomUUID() + "@example.com";
        profileService.createFromRegistration(authUserId, email, "Priya", "Sharma");

        String token = mintToken(authUserId, List.of());
        ResponseEntity<Map> get = rest.getForEntity(url("/api/v1/users/me"), Map.class);
        // ensure auth header
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        get = rest.exchange(url("/api/v1/users/me"), HttpMethod.GET, new HttpEntity<>(h), Map.class);
        assertThat(get.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map data = (Map) get.getBody().get("data");
        assertThat(data.get("email")).isEqualTo(email.toLowerCase());

        Map<String, Object> patchBody = new LinkedHashMap<>();
        patchBody.put("firstName", "Updated");
        patchBody.put("marketingOptIn", true);
        ResponseEntity<Map> patch = rest.exchange(url("/api/v1/users/me"), HttpMethod.PATCH,
                new HttpEntity<>(patchBody, jsonHeaders(token)), Map.class);
        assertThat(patch.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map pdata = (Map) patch.getBody().get("data");
        assertThat(pdata.get("firstName")).isEqualTo("Updated");
        assertThat(pdata.get("marketingOptIn")).isEqualTo(true);
    }

    @Test
    void addressCrudDefaultAndPromotion() {
        UUID authUserId = UUID.randomUUID();
        String email = "addr-" + UUID.randomUUID() + "@example.com";
        profileService.createFromRegistration(authUserId, email, "Addr", "User");
        String token = mintToken(authUserId, List.of());

        // create first address -> default
        Map<String, Object> a1 = new LinkedHashMap<>();
        a1.put("recipientName", "Priya Sharma");
        a1.put("phone", "+919876543210");
        a1.put("line1", "42, Rose Villa");
        a1.put("city", "Bengaluru");
        a1.put("state", "Karnataka");
        a1.put("postalCode", "560038");
        ResponseEntity<Map> c1 = rest.postForEntity(url("/api/v1/users/me/addresses"), new HttpEntity<>(a1, jsonHeaders(token)), Map.class);
        assertThat(c1.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id1 = (String) ((Map) c1.getBody().get("data")).get("addressId");
        assertThat(((Map) c1.getBody().get("data")).get("isDefault")).isEqualTo(true);

        // create second
        Map<String, Object> a2 = new LinkedHashMap<>(a1);
        a2.put("label", "Work");
        a2.put("recipientName", "Priya Work");
        ResponseEntity<Map> c2 = rest.postForEntity(url("/api/v1/users/me/addresses"), new HttpEntity<>(a2, jsonHeaders(token)), Map.class);
        assertThat(c2.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id2 = (String) ((Map) c2.getBody().get("data")).get("addressId");
        assertThat(((Map) c2.getBody().get("data")).get("isDefault")).isEqualTo(false);

        // list
        ResponseEntity<Map> list = rest.exchange(url("/api/v1/users/me/addresses"), HttpMethod.GET, new HttpEntity<>(jsonHeaders(token)), Map.class);
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<?> items = (List<?>) list.getBody().get("data");
        assertThat(items).hasSize(2);

        // get
        ResponseEntity<Map> get = rest.getForEntity(url("/api/v1/users/me/addresses/" + id1), Map.class);
        // need auth header; redo
        get = rest.exchange(url("/api/v1/users/me/addresses/" + id1), HttpMethod.GET, new HttpEntity<>(jsonHeaders(token)), Map.class);
        assertThat(get.getStatusCode()).isEqualTo(HttpStatus.OK);

        // update second makeDefault
        Map<String, Object> up = new LinkedHashMap<>();
        up.put("makeDefault", true);
        ResponseEntity<Map> upd = rest.exchange(url("/api/v1/users/me/addresses/" + id2), HttpMethod.PUT, new HttpEntity<>(up, jsonHeaders(token)), Map.class);
        assertThat(upd.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map) upd.getBody().get("data")).get("isDefault")).isEqualTo(true);

        // set default back to first via endpoint
        ResponseEntity<Map> sd = rest.exchange(url("/api/v1/users/me/addresses/" + id1 + "/default"), HttpMethod.PUT, new HttpEntity<>(jsonHeaders(token)), Map.class);
        assertThat(sd.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map) sd.getBody().get("data")).get("isDefault")).isEqualTo(true);

        // delete first (default) -> promotes remaining
        ResponseEntity<Void> del = rest.exchange(url("/api/v1/users/me/addresses/" + id1), HttpMethod.DELETE, new HttpEntity<>(jsonHeaders(token)), Void.class);
        assertThat(del.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // second should now be default
        ResponseEntity<Map> get2 = rest.exchange(url("/api/v1/users/me/addresses/" + id2), HttpMethod.GET, new HttpEntity<>(jsonHeaders(token)), Map.class);
        assertThat(((Map) get2.getBody().get("data")).get("isDefault")).isEqualTo(true);

        // deleted address returns 404
        ResponseEntity<Map> gone = rest.exchange(url("/api/v1/users/me/addresses/" + id1), HttpMethod.GET, new HttpEntity<>(jsonHeaders(token)), Map.class);
        assertThat(gone.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void ownershipReturns404() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        profileService.createFromRegistration(u1, "u1-" + UUID.randomUUID() + "@example.com", "U", "One");
        profileService.createFromRegistration(u2, "u2-" + UUID.randomUUID() + "@example.com", "U", "Two");

        // u1 creates address
        String t1 = mintToken(u1, List.of());
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("recipientName", "Owner");
        a.put("phone", "1234567890");
        a.put("line1", "line1 address");
        a.put("city", "City");
        a.put("state", "State");
        a.put("postalCode", "123456");
        ResponseEntity<Map> c = rest.postForEntity(url("/api/v1/users/me/addresses"), new HttpEntity<>(a, jsonHeaders(t1)), Map.class);
        String addrId = (String) ((Map) c.getBody().get("data")).get("addressId");

        // u2 tries to read u1's address -> 404
        String t2 = mintToken(u2, List.of());
        ResponseEntity<Map> r = rest.exchange(url("/api/v1/users/me/addresses/" + addrId), HttpMethod.GET, new HttpEntity<>(jsonHeaders(t2)), Map.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void internalAddressRequiresMatchingSubject() {
        UUID authUserId = UUID.randomUUID();
        profileService.createFromRegistration(authUserId, "int-" + UUID.randomUUID() + "@example.com", "Int", "User");
        String token = mintToken(authUserId, List.of());

        // create address
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("recipientName", "Internal");
        a.put("phone", "1234567890");
        a.put("line1", "line1 address");
        a.put("city", "City");
        a.put("state", "State");
        a.put("postalCode", "123456");
        ResponseEntity<Map> c = rest.postForEntity(url("/api/v1/users/me/addresses"), new HttpEntity<>(a, jsonHeaders(token)), Map.class);
        String addrId = (String) ((Map) c.getBody().get("data")).get("addressId");

        // matching subject -> 200
        ResponseEntity<Map> ok = rest.exchange(url("/internal/v1/users/" + authUserId + "/addresses/" + addrId),
                HttpMethod.GET, new HttpEntity<>(internalHeaders(token)), Map.class);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);

        // mismatched subject -> 404
        UUID other = UUID.randomUUID();
        profileService.createFromRegistration(other, "other-" + UUID.randomUUID() + "@example.com", "Other", "User");
        String otherToken = mintToken(other, List.of());
        ResponseEntity<Map> bad = rest.exchange(url("/internal/v1/users/" + authUserId + "/addresses/" + addrId),
                HttpMethod.GET, new HttpEntity<>(internalHeaders(otherToken)), Map.class);
        assertThat(bad.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void adminSearchRequiresPermission() {
        UUID authUserId = UUID.randomUUID();
        profileService.createFromRegistration(authUserId, "admin-" + UUID.randomUUID() + "@example.com", "Admin", "Target");

        // without permission -> 403
        String noPerm = mintToken(UUID.randomUUID(), List.of());
        ResponseEntity<Map> forbidden = rest.exchange(url("/api/v1/admin/customers"), HttpMethod.GET, new HttpEntity<>(jsonHeaders(noPerm)), Map.class);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // with permission -> 200
        String adminToken = mintToken(UUID.randomUUID(), List.of("customer.read"));
        ResponseEntity<Map> ok = rest.exchange(url("/api/v1/admin/customers?query=Admin"), HttpMethod.GET, new HttpEntity<>(jsonHeaders(adminToken)), Map.class);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
