package com.slicko.order.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.config.DownstreamClientConfig;
import com.slicko.order.config.ServiceProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Regression test for the JsonNode parsing bug in the order downstream clients.
 * Reading {@code JsonNode.class} directly failed in every client because the
 * WebMVC Jackson 3 converter cannot construct the Jackson 2 {@code JsonNode}
 * type. Each client now reads text and parses with the shared ObjectMapper.
 * This test drives the real clients over HTTP to a stub server.
 */
class DownstreamClientsParsingTest {

    private HttpServer server;
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private String baseUrl;

    private CatalogClient catalogClient;
    private SellerClient sellerClient;
    private UserClient userClient;

    private record Recorded(String method, String path, String caller, String auth, String body) {
    }

    @BeforeEach
    void setUp() throws IOException {
        // Simulate a customer request context: the order clients must forward
        // the caller's JWT, like PaymentClient does, or the receiving services
        // reject the internal call with 401.
        Jwt customerJwt = Jwt.withTokenValue("customer-token")
                .header("alg", "none")
                .subject(UUID.randomUUID().toString())
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(customerJwt));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", this::handle);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        var service = new ServiceProperties.Service(baseUrl);
        var properties = new ServiceProperties(service, service, service, service, service, service);
        var config = new DownstreamClientConfig();
        var headers = new InternalServiceHeaders("slicko-order", "test-internal-token-0123456789abcdef");
        var mapper = new ObjectMapper();
        catalogClient = new CatalogClient(config.catalogRestClient(properties), headers, mapper);
        sellerClient = new SellerClient(config.sellerRestClient(properties), headers, mapper);
        userClient = new UserClient(config.userRestClient(properties), headers, mapper);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void catalogClientParsesCheckoutValidationEnvelope() {
        var response = catalogClient.validateCheckout(
                java.util.Map.of("lines", List.of(java.util.Map.of("sku", "SKU-1"))));

        assertThat(response.path("data").path("valid").asBoolean()).isTrue();
        assertThat(response.path("data").path("lines")).hasSize(1);
        assertThat(response.path("data").path("lines").get(0).path("sku").asText())
                .isEqualTo("SKU-1");
        assertThat(requests).anyMatch(r -> r.method().equals("POST")
                && r.path().equals("/internal/v1/products/checkout-validation")
                && "slicko-order".equals(r.caller())
                && "Bearer customer-token".equals(r.auth()));
    }

    @Test
    void sellerClientParsesEligibilityEnvelope() {
        UUID sellerId = UUID.randomUUID();
        var response = sellerClient.checkEligibility(List.of(sellerId));

        assertThat(response.path("data").path("sellers")).hasSize(1);
        assertThat(response.path("data").path("sellers").get(0).path("sellerId").asText())
                .isEqualTo(sellerId.toString());
        assertThat(response.path("data").path("sellers").get(0).path("eligible").asBoolean())
                .isTrue();
        assertThat(requests).anyMatch(r -> r.method().equals("POST")
                && r.path().equals("/internal/v1/sellers/eligibility/bulk")
                && "slicko-order".equals(r.caller())
                && "Bearer customer-token".equals(r.auth()));
    }

    @Test
    void sellerClientResolvesSellerIdForUser() {
        UUID expectedSellerId = sellerIdForUser();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(UUID.randomUUID().toString())
                .build();

        UUID result = sellerClient.sellerId(jwt);

        assertThat(result).isEqualTo(expectedSellerId);
        assertThat(requests).anyMatch(r -> r.method().equals("GET")
                && r.path().startsWith("/internal/v1/sellers/by-user/")
                && "Bearer test-token".equals(r.auth()));
    }

    @Test
    void userClientParsesAddressEnvelope() {
        UUID customerId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();

        var response = userClient.getAddress(customerId, addressId);

        assertThat(response.path("data").path("id").asText()).isEqualTo(addressId.toString());
        assertThat(response.path("data").path("city").asText()).isEqualTo("Pune");
        assertThat(requests).anyMatch(r -> r.method().equals("GET")
                && r.path().equals("/internal/v1/users/" + customerId + "/addresses/" + addressId)
                && "slicko-order".equals(r.caller())
                && "Bearer customer-token".equals(r.auth()));
    }

    @Test
    void clientsOmitBearerWhenNoCustomerTokenInContext() {
        // Scheduled work has no request context. The call must still go out
        // with the caller headers and without a bearer token.
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("system", null));

        userClient.getAddress(UUID.randomUUID(), UUID.randomUUID());

        assertThat(requests).anyMatch(r -> r.path().startsWith("/internal/v1/users/")
                && "slicko-order".equals(r.caller())
                && r.auth() == null);
    }

    @Test
    void sellerClientRejectsBlankSellerId() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("no-seller-user")
                .build();

        assertThatThrownBy(() -> sellerClient.sellerId(jwt))
                .hasMessageContaining("No seller account for this user");
    }

    private UUID sellerIdForUser() {
        return UUID.fromString("11111111-2222-4333-8444-555555555555");
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String body;
        try (InputStream in = exchange.getRequestBody()) {
            body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        requests.add(new Recorded(
                exchange.getRequestMethod(), path,
                exchange.getRequestHeaders().getFirst("X-Caller-Service"),
                exchange.getRequestHeaders().getFirst("Authorization"),
                body));

        String response;
        if (path.equals("/internal/v1/products/checkout-validation")) {
            response = """
                    {"data":{"valid":true,"lines":[{"sku":"SKU-1","valid":true,
                     "sellerId":"11111111-2222-4333-8444-555555555555"}]},
                     "meta":{"correlationId":"stub"}}
                    """;
        } else if (path.equals("/internal/v1/sellers/eligibility/bulk")) {
            String sellerId = extractSellerId(body);
            response = """
                    {"data":{"sellers":[{"sellerId":"%s","eligible":true}]},
                     "meta":{"correlationId":"stub"}}
                    """.formatted(sellerId);
        } else if (path.startsWith("/internal/v1/sellers/by-user/")) {
            if (path.contains("no-seller-user")) {
                response = "{\"data\":{\"sellerId\":\"\"},\"meta\":{}}";
            } else {
                response = """
                        {"data":{"sellerId":"%s"},"meta":{"correlationId":"stub"}}
                        """.formatted(sellerIdForUser());
            }
        } else if (path.startsWith("/internal/v1/users/")) {
            String addressId = path.substring(path.lastIndexOf('/') + 1);
            response = """
                    {"data":{"id":"%s","city":"Pune"},"meta":{"correlationId":"stub"}}
                    """.formatted(addressId);
        } else {
            response = "{\"code\":\"NOT_FOUND\"}";
        }
        send(exchange, 200, response);
    }

    private static String extractSellerId(String body) {
        int start = body.indexOf("\"sellerIds\"");
        int bracket = body.indexOf('[', start);
        int end = body.indexOf(']', bracket);
        String inside = body.substring(bracket + 1, end).replace("\"", "").trim();
        return inside.isEmpty() ? UUID.randomUUID().toString() : inside.split(",")[0].trim();
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
