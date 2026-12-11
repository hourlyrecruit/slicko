package com.slicko.cart.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.ApiError;
import com.slicko.common.error.ApiResponse;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import feign.Feign;
import feign.jackson.JacksonDecoder;
import feign.jackson.JacksonEncoder;
import org.springframework.cloud.openfeign.support.SpringMvcContract;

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

/**
 * Wire test for the cart inventory client. The server is a plain HTTP stub
 * that records the request and returns the exact JSON the inventory service
 * sends for {@code GET /internal/v1/inventory/availability}. This proves the
 * client sends the product, seller and quantity parameters the endpoint needs
 * and reads the single-object envelope the endpoint returns.
 */
class InventoryClientWireTest {

    private HttpServer server;
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private InventoryClient client;

    private record Recorded(String method, String uri, String caller, String token, String auth) {
    }

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", this::handle);
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        ObjectMapper mapper = new ObjectMapper();
        mapper.findAndRegisterModules();

        client = Feign.builder()
            .contract(new SpringMvcContract())
            .encoder(new JacksonEncoder(mapper))
            .decoder(new JacksonDecoder(mapper))
            .errorDecoder((key, response) -> {
                byte[] body;
                try (InputStream in = response.body().asInputStream()) {
                    body = in.readAllBytes();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                if (response.status() == 404) {
                    try {
                        ApiError error = mapper.readValue(body, ApiError.class);
                        return new feign.FeignException.NotFound(
                            error.message(), feign.Request.create(
                                feign.Request.HttpMethod.GET, response.request().url(),
                                response.request().headers(), null, null, null),
                            body, response.headers());
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                }
                return feign.FeignException.errorStatus(key, response);
            })
            .requestInterceptor(template -> {
                template.header("X-Caller-Service", "slicko-cart");
                template.header("X-Internal-Service-Token", "client-token");
                template.header("Authorization", "Bearer customer-token");
            })
            .target(InventoryClient.class, baseUrl);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    // The inventory endpoint returns one object in the envelope, not a list.
    @Test
    void sendsProductSellerAndQuantity_andParsesSingleObject() {
        UUID productId = UUID.fromString("88888888-8888-4888-8888-888888888888");
        UUID sellerId = UUID.fromString("66666666-6666-4666-8666-666666666666");

        ApiResponse<InventoryAvailabilityResponse> response =
            client.getAvailability(productId, sellerId, 3);

        assertThat(response).isNotNull();
        assertThat(response.data()).isNotNull();
        assertThat(response.data().productId()).isEqualTo(productId);
        assertThat(response.data().sellerId()).isEqualTo(sellerId);
        assertThat(response.data().sku()).isEqualTo("STUB-SKU-RED");
        assertThat(response.data().requestedQuantity()).isEqualTo(3);
        assertThat(response.data().availableQuantity()).isEqualTo(9);
        assertThat(response.data().available()).isTrue();

        assertThat(requests).hasSize(1);
        Recorded recorded = requests.get(0);
        assertThat(recorded.method()).isEqualTo("GET");
        assertThat(recorded.uri())
            .isEqualTo("/internal/v1/inventory/availability?productId=" + productId
                + "&sellerId=" + sellerId + "&quantity=3");
        assertThat(recorded.caller()).isEqualTo("slicko-cart");
        assertThat(recorded.token()).isEqualTo("client-token");
        assertThat(recorded.auth()).isEqualTo("Bearer customer-token");
    }

    // The inventory service answers 404 with the shared error body when no
    // stock row exists for the product and seller pair.
    @Test
    void notFoundForUnknownPair_surfaces404() {
        UUID productId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> client.getAvailability(productId, sellerId, 1))
            .isInstanceOf(feign.FeignException.NotFound.class)
            .hasMessageContaining("Inventory not found for product ID: " + productId);

        assertThat(requests).hasSize(1);
        assertThat(requests.get(0).uri())
            .isEqualTo("/internal/v1/inventory/availability?productId=" + productId
                + "&sellerId=" + sellerId + "&quantity=1");
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getRawQuery();
        requests.add(new Recorded(
            exchange.getRequestMethod(),
            path + (query == null ? "" : "?" + query),
            exchange.getRequestHeaders().getFirst("X-Caller-Service"),
            exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"),
            exchange.getRequestHeaders().getFirst("Authorization")));
        try (InputStream in = exchange.getRequestBody()) {
            in.readAllBytes();
        }

        if (!"/internal/v1/inventory/availability".equals(path)) {
            send(exchange, 404, "{\"code\":\"NOT_FOUND\",\"message\":\"no such path\"}");
            return;
        }

        String productId = param(query, "productId");
        String sellerId = param(query, "sellerId");
        String quantity = param(query, "quantity");

        // Fixed pair answers 200; every other pair answers the real 404 body.
        if ("88888888-8888-4888-8888-888888888888".equals(productId)
            && "66666666-6666-4666-8666-666666666666".equals(sellerId)) {
            send(exchange, 200, """
                {"data":{"productId":"%s","sellerId":"%s","sku":"STUB-SKU-RED",
                 "requestedQuantity":%s,"availableQuantity":9,"available":true},
                 "meta":{"correlationId":"wire-test"}}
                """.formatted(productId, sellerId, quantity));
        } else {
            send(exchange, 404, """
                {"timestamp":"2026-12-11T00:00:00Z","status":404,"code":"NOT_FOUND",
                 "message":"Inventory not found for product ID: %s and seller ID: %s",
                 "path":"/internal/v1/inventory/availability","correlationId":"wire-test",
                 "errors":[]}
                """.formatted(productId, sellerId));
        }
    }

    private static String param(String query, String name) {
        if (query == null) {
            return "";
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(name)) {
                return pair.substring(eq + 1);
            }
        }
        return "";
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
