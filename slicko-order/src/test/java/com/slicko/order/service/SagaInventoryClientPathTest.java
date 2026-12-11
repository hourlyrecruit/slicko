package com.slicko.order.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.client.InternalServiceHeaders;
import com.slicko.order.client.InventoryClient;
import com.slicko.order.client.PaymentClient;
import com.slicko.order.config.DownstreamClientConfig;
import com.slicko.order.config.ServiceProperties;
import com.slicko.order.entity.Order;
import com.slicko.order.entity.OrderItem;
import com.slicko.order.entity.SagaState;
import com.slicko.order.entity.SellerOrder;
import com.slicko.order.enums.FulfilmentType;
import com.slicko.order.enums.SagaStatus;
import com.slicko.order.enums.SagaStep;
import com.slicko.order.repository.OrderItemRepository;
import com.slicko.order.repository.OrderRepository;
import com.slicko.order.repository.OutboxEventRepository;
import com.slicko.order.repository.SagaRepository;
import com.slicko.order.repository.SellerOrderRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Permanent regression test for the order-service client path to inventory.
 *
 * <p>It drives the real {@link SagaOperationsImpl} and {@link InventoryClient}
 * (built by the production {@link DownstreamClientConfig}) over real HTTP
 * against a stub inventory server. The stub keeps the inventory side's
 * contract: a reserve commits, then the response is lost to a read timeout,
 * and the order must compensate by releasing by order id.
 */
class SagaInventoryClientPathTest {

    private static final String SKU_A = "CLIENT-PATH-A-RED";
    private static final String SKU_B = "CLIENT-PATH-B-BLUE";

    private UUID orderId;
    private UUID sagaId;
    private UUID sellerA;
    private UUID sellerB;

    private HttpServer server;
    private StubInventory inventory;

    // Order-side state the production code reads through these repositories.
    private SagaState saga;
    private Order order;
    private List<OrderItem> items;
    private SagaOperationsImpl operations;

    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private final AtomicReference<String> reserveMode = new AtomicReference<>("ok");

    @BeforeEach
    void setUp() throws IOException {
        orderId = UUID.randomUUID();
        sagaId = UUID.randomUUID();
        sellerA = UUID.randomUUID();
        sellerB = UUID.randomUUID();
        inventory = new StubInventory();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/internal/v1/inventory/reservations", this::handle);
        server.start();

        var properties = new ServiceProperties(
                svc("http://127.0.0.1:1"), svc("http://127.0.0.1:1"), svc("http://127.0.0.1:1"),
                svc("http://127.0.0.1:1"),
                svc("http://127.0.0.1:" + server.getAddress().getPort()),
                svc("http://127.0.0.1:1"));
        var config = new DownstreamClientConfig();
        var restClient = config.inventoryRestClient(properties);
        ObjectMapper mapper = new ObjectMapper();
        var client = new InventoryClient(restClient, new InternalServiceHeaders("slicko-order", "test-internal-token-0123456789abcdef"), mapper);

        items = List.of(
                item(orderId, sellerA, SKU_A, 2),
                item(orderId, sellerB, SKU_B, 1));

        saga = SagaState.builder()
                .sagaId(sagaId)
                .orderId(orderId)
                .customerAuthUserId(UUID.randomUUID())
                .currentStep(SagaStep.ORDER_WRITTEN)
                .status(SagaStatus.IN_PROGRESS)
                .attempts(0)
                .startedAt(java.time.Instant.now())
                .updatedAt(java.time.Instant.now())
                .version(0L)
                .build();
        order = Order.builder()
                .publicId(orderId)
                .orderNumber("ORD-CLIENT-PATH-1")
                .customerAuthUserId(UUID.randomUUID())
                .currency("INR")
                .itemCount(2)
                .sellerCount(2)
                .subtotalPaise(300_00L)
                .grandTotalPaise(300_00L)
                .shippingAddressSnapshot("{}")
                .placedAt(java.time.Instant.now())
                .createdAt(java.time.Instant.now())
                .updatedAt(java.time.Instant.now())
                .version(0L)
                .items(new java.util.ArrayList<>(items))
                .build();

        SagaRepository sagaRepository = mock(SagaRepository.class);
        when(sagaRepository.findBySagaId(sagaId)).thenReturn(Optional.of(saga));
        when(sagaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        OrderItemRepository orderItemRepository = mock(OrderItemRepository.class);
        when(orderItemRepository.findByOrder_Id(any())).thenReturn(items);

        OrderRepository orderRepository = mock(OrderRepository.class);
        when(orderRepository.findByPublicId(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SellerOrderRepository sellerOrderRepository = mock(SellerOrderRepository.class);
        when(sellerOrderRepository.findByOrder_Id(any())).thenReturn(List.of());

        OutboxEventRepository outboxRepository = mock(OutboxEventRepository.class);
        when(outboxRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        operations = new SagaOperationsImpl(
                sagaRepository, orderItemRepository, orderRepository, sellerOrderRepository,
                client, mock(PaymentClient.class), outboxRepository, mapper);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void reserveSatisfiesTheOrderEnvelopeAndStoresReservationIds() {
        operations.reserveInventory(sagaId);

        JsonNode payload = read(saga.getPayload());
        assertThat(payload.path("status").asText()).isEqualTo("RESERVED");
        assertThat(payload.path("reservations")).hasSize(2);
        assertThat(payload.path("reservations").get(0).path("reservationId").asText()).hasSize(36);

        // The order client sent the saga id as the idempotency key.
        var reserve = requests.stream()
                .filter(r -> r.method().equals("POST") && r.path().equals("/internal/v1/inventory/reservations"))
                .findFirst().orElseThrow();
        assertThat(reserve.idempotencyKey()).isEqualTo(sagaId.toString());
        assertThat(reserve.caller()).isEqualTo("slicko-order");
        assertThat(reserve.body()).contains("\"orderId\":\"" + orderId + "\"");
        assertThat(reserve.body()).contains("\"sku\":\"" + SKU_A + "\"");
        assertThat(reserve.body()).contains("\"sku\":\"" + SKU_B + "\"");

        assertThat(inventory.stock(SKU_A)).containsExactly(10, 2, 8);
        assertThat(inventory.stock(SKU_B)).containsExactly(3, 1, 2);
    }

    @Test
    void lostResponseAfterTimeoutTriggersReleaseByOrderId() {
        reserveMode.set("timeout");

        long start = System.nanoTime();
        assertThatThrownBy(() -> operations.reserveInventory(sagaId))
                .satisfies(ex -> {
                    Throwable cause = ex.getCause();
                    assertThat(cause).isNotNull();
                    assertThat(cause.toString())
                            .contains("SocketTimeoutException")
                            .contains("Read timed out");
                });
        long elapsedMs = Duration.ofNanos(System.nanoTime() - start).toMillis();

        // The production inventory client times out at 5s, then compensates.
        assertThat(elapsedMs).isGreaterThanOrEqualTo(4_500L).isLessThan(15_000L);

        assertThat(inventory.stock(SKU_A)).containsExactly(10, 0, 10);
        assertThat(inventory.stock(SKU_B)).containsExactly(3, 0, 3);
        assertThat(inventory.activeReservations(orderId)).isZero();

        var releases = requests.stream()
                .filter(r -> r.path().endsWith("/release") && r.body().contains("CHECKOUT_RESERVE_AMBIGUOUS"))
                .toList();
        assertThat(releases).hasSize(1);
        assertThat(releases.get(0).path())
                .isEqualTo("/internal/v1/inventory/reservations/by-order/" + orderId + "/release");
        assertThat(releases.get(0).caller()).isEqualTo("slicko-order");
    }

    @Test
    void invalidReservationResponseTriggersReleaseByOrderId() {
        reserveMode.set("garbled");

        assertThatThrownBy(() -> operations.reserveInventory(sagaId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("invalid reservation");

        var releases = requests.stream()
                .filter(r -> r.body().contains("CHECKOUT_RESERVE_AMBIGUOUS"))
                .toList();
        assertThat(releases).hasSize(1);
        assertThat(releases.get(0).path())
                .isEqualTo("/internal/v1/inventory/reservations/by-order/" + orderId + "/release");
        assertThat(inventory.stock(SKU_A)).containsExactly(10, 0, 10);
        assertThat(inventory.stock(SKU_B)).containsExactly(3, 0, 3);
    }

    @Test
    void inventoryNotFoundIsMappedToAValidationErrorNotA500() {
        reserveMode.set("notfound");

        assertThatThrownBy(() -> operations.reserveInventory(sagaId))
                .isInstanceOf(com.slicko.order.exception.OrderServiceException.class)
                .hasFieldOrPropertyWithValue("code",
                        com.slicko.common.error.ErrorCode.VALIDATION_FAILED);

        assertThat(inventory.activeReservations(orderId)).isZero();
    }

    @Test
    void insufficientStockPropagatesAndLeavesNoPartialReservation() {
        // Seed far too little stock for the second line.
        inventory.seedWrongSkuQuantity("client-path-insufficient");

        items.get(0).setSku("client-path-insufficient");
        items.get(1).setSku("client-path-insufficient");
        items.get(1).setQuantity(99);

        // The inventory 409 is now mapped to the checkout contract's own
        // INSUFFICIENT_STOCK error instead of leaking as HTTP 500.
        assertThatThrownBy(() -> operations.reserveInventory(sagaId))
                .isInstanceOf(com.slicko.order.exception.OrderServiceException.class)
                .hasFieldOrPropertyWithValue("code",
                        com.slicko.common.error.ErrorCode.INSUFFICIENT_STOCK);

        assertThat(inventory.stock("client-path-insufficient")).containsExactly(0, 0, 0);
        assertThat(inventory.activeReservations(orderId)).isZero();

        var releases = requests.stream()
                .filter(r -> r.body().contains("CHECKOUT_RESERVE_AMBIGUOUS"))
                .toList();
        assertThat(releases).hasSize(1);
    }

    // --- stub inventory server -------------------------------------------------------------

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        String body = readBody(exchange);
        requests.add(new RecordedRequest(
                method, path,
                exchange.getRequestHeaders().getFirst("X-Caller-Service"),
                exchange.getRequestHeaders().getFirst("Idempotency-Key"),
                body));

        try {
            if (path.equals("/internal/v1/inventory/reservations")) {
                handleReserve(exchange, body);
            } else if (path.startsWith("/internal/v1/inventory/reservations/by-order/")
                    && path.endsWith("/release")) {
                handleReleaseByOrder(exchange, path);
            } else {
                send(exchange, 404, "{\"code\":\"NOT_FOUND\"}");
            }
        } catch (IOException ignored) {
            // Client may already have timed out; nothing to send.
        }
    }

    private void handleReserve(HttpExchange exchange, String body) throws IOException {
        JsonNode request;
        try {
            request = new ObjectMapper().readTree(body);
        } catch (Exception e) {
            send(exchange, 400, "{\"code\":\"VALIDATION\"}");
            return;
        }
        UUID requestedOrderId = UUID.fromString(request.path("orderId").asText());

        boolean insufficient = inventory.tryReserve(requestedOrderId, request.path("lines"));
        if (!insufficient) {
            send(exchange, 409, """
                    {"code":"INSUFFICIENT_STOCK","message":"Insufficient stock","meta":{"correlationId":"stub"}}
                    """);
            return;
        }

        if ("timeout".equals(reserveMode.get())) {
            sleepQuietly(8_000);
            send(exchange, 201, inventory.reserveBody(requestedOrderId));
            return;
        }
        if ("notfound".equals(reserveMode.get())) {
            send(exchange, 404, """
                    {"code":"NOT_FOUND","message":"Inventory not found for seller and SKU"}
                    """);
            return;
        }
        if ("garbled".equals(reserveMode.get())) {
            send(exchange, 201, """
                    {"data":{"orderId":"%s","status":"RESERVED","reservations":[],"meta":{}}}
                    """.formatted(requestedOrderId));
            return;
        }
        send(exchange, 201, inventory.reserveBody(requestedOrderId));
    }

    private void handleReleaseByOrder(HttpExchange exchange, String path) throws IOException {
        String id = path.substring(path.lastIndexOf("/by-order/") + "/by-order/".length(),
                path.lastIndexOf("/release"));
        UUID releasedOrderId;
        try {
            releasedOrderId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            send(exchange, 400, "{\"code\":\"VALIDATION\"}");
            return;
        }
        send(exchange, 200, inventory.releaseBody(releasedOrderId));
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static JsonNode read(String json) {
        try {
            return new ObjectMapper().readTree(json);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static ServiceProperties.Service svc(String baseUrl) {
        return new ServiceProperties.Service(baseUrl);
    }

    private OrderItem item(UUID orderPublicId, UUID sellerId, String sku, int quantity) {
        SellerOrder sellerOrder = SellerOrder.builder()
                .publicId(UUID.randomUUID())
                .sellerOrderNumber("SO-" + UUID.randomUUID().toString().substring(0, 8))
                .sellerId(sellerId)
                .sellerNameSnapshot("Seller")
                .fulfilmentType(FulfilmentType.SELLER_FULFILLED)
                .subtotalPaise(100_00L)
                .totalPaise(100_00L)
                .version(0L)
                .build();
        return OrderItem.builder()
                .publicId(UUID.randomUUID())
                .order(order)
                .sellerOrder(sellerOrder)
                .productId(UUID.randomUUID())
                .sku(sku)
                .productNameSnapshot("Product")
                .sellerId(sellerId)
                .unitPricePaise(100_00L)
                .quantity(quantity)
                .lineTotalPaise(100_00L * quantity)
                .currency("INR")
                .build();
    }

    private record RecordedRequest(String method, String path, String caller, String idempotencyKey, String body) {
    }

    /** Minimal inventory state machine mirroring the real service contract. */
    private static final class StubInventory {

        private record Line(String sku, int quantity, UUID reservationId, String status) {
        }

        private final java.util.Map<String, int[]> stock = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<UUID, List<Line>> reservations = new java.util.concurrent.ConcurrentHashMap<>();

        StubInventory() {
            stock.put(SKU_A, new int[] {10, 0, 10});
            stock.put(SKU_B, new int[] {3, 0, 3});
        }

        void seedWrongSkuQuantity(String sku) {
            stock.put(sku, new int[] {0, 0, 0});
        }

        /** Returns true when every line was reserved; false when any line lacks stock. */
        synchronized boolean tryReserve(UUID orderId, JsonNode lines) {
            for (JsonNode line : lines) {
                int[] row = stock.get(line.path("sku").asText());
                int qty = line.path("quantity").asInt(0);
                if (row == null || row[2] < qty) {
                    return false;
                }
            }
            List<Line> created = new java.util.ArrayList<>();
            for (JsonNode line : lines) {
                String sku = line.path("sku").asText();
                int qty = line.path("quantity").asInt(0);
                int[] row = stock.get(sku);
                row[1] += qty;
                row[2] -= qty;
                created.add(new Line(sku, qty, UUID.randomUUID(), "RESERVED"));
            }
            reservations.put(orderId, created);
            return true;
        }

        synchronized String reserveBody(UUID orderId) {
            List<Line> lines = reservations.getOrDefault(orderId, List.of());
            StringBuilder body = new StringBuilder("{\"data\":{\"orderId\":\"");
            body.append(orderId).append("\",\"status\":\"RESERVED\",\"expiresAt\":\"2026-12-10T00:00:00Z\",\"reservations\":[");
            for (int i = 0; i < lines.size(); i++) {
                Line line = lines.get(i);
                if (i > 0) body.append(',');
                body.append("{\"reservationId\":\"").append(line.reservationId())
                        .append("\",\"sku\":\"").append(line.sku())
                        .append("\",\"quantity\":").append(line.quantity())
                        .append(",\"status\":\"").append(line.status()).append("\"}");
            }
            body.append("]},\"meta\":{\"correlationId\":\"stub\"}}");
            return body.toString();
        }

        synchronized String releaseBody(UUID orderId) {
            List<Line> lines = reservations.getOrDefault(orderId, List.of());
            boolean active = lines.stream().anyMatch(l -> l.status().equals("RESERVED"));
            String status = active ? "RELEASED" : "NONE";
            List<Line> released = new java.util.ArrayList<>();
            for (Line line : lines) {
                if (line.status().equals("RESERVED")) {
                    int[] row = stock.get(line.sku());
                    if (row != null) {
                        row[1] -= line.quantity();
                        row[2] += line.quantity();
                    }
                    released.add(new Line(line.sku(), line.quantity(), line.reservationId(), "RELEASED"));
                }
            }
            if (active) {
                reservations.put(orderId, released.isEmpty() ? List.of() : lines.stream()
                        .map(l -> new Line(l.sku(), l.quantity(), l.reservationId(), "RELEASED")).toList());
            }
            StringBuilder body = new StringBuilder("{\"data\":{\"orderId\":\"");
            body.append(orderId).append("\",\"status\":\"").append(status).append("\",\"reservations\":[");
            for (int i = 0; i < released.size(); i++) {
                Line line = released.get(i);
                if (i > 0) body.append(',');
                body.append("{\"reservationId\":\"").append(line.reservationId())
                        .append("\",\"sku\":\"").append(line.sku())
                        .append("\",\"quantity\":").append(line.quantity())
                        .append(",\"status\":\"RELEASED\"}");
            }
            body.append("]},\"meta\":{\"correlationId\":\"stub\"}}");
            return body.toString();
        }

        int[] stock(String sku) {
            int[] row = stock.get(sku);
            return row == null ? new int[] {0, 0, 0} : row.clone();
        }

        int activeReservations(UUID orderId) {
            return (int) reservations.getOrDefault(orderId, List.of()).stream()
                    .filter(l -> l.status().equals("RESERVED")).count();
        }
    }
}
