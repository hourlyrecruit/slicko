package com.slicko.order.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.dto.request.CheckoutRequest;
import com.slicko.order.dto.response.ApiResponse;
import com.slicko.order.dto.response.CheckoutResponse;
import com.slicko.order.entity.*;
import com.slicko.order.enums.*;
import com.slicko.order.exception.CheckoutException;
import com.slicko.order.exception.ErrorCode;
import com.slicko.order.exception.OrderServiceException;
import com.slicko.order.client.CatalogClient;
import com.slicko.order.client.UserClient;
import com.slicko.order.client.SellerClient;
import com.slicko.order.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.util.*;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CheckoutService {

    private final CheckoutValidator checkoutValidator;
    private final IdempotencyService idempotencyService;
    private final SagaOrchestrator sagaOrchestrator;
    private final CatalogClient catalogClient;
    private final UserClient userClient;
    private final SellerClient sellerClient;
    private final OrderRepository orderRepository;
    private final SellerOrderRepository sellerOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final SagaRepository sagaRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public void validateCheckoutRequest(
        CheckoutRequest request
    ) {
        checkoutValidator.validate(request);
    }

    @Transactional
    public ApiResponse<CheckoutResponse> checkout(
        CheckoutRequest request,
        String idempotencyKey,
        UUID customerId,
        String customerEmail
    ) {
        validateCheckoutRequest(request);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw CheckoutException.validation("Idempotency-Key must contain 1 to 128 characters");
        }

        idempotencyService.lockScope(customerId, idempotencyKey);
        Optional<IdempotencyService.ReplayResult> replay =
            idempotencyService.findReplay(customerId, idempotencyKey, request);
        if (replay.isPresent()) {
            return new ApiResponse<>(
                objectMapper.convertValue(replay.get().body(), CheckoutResponse.class),
                new ApiResponse.Meta(UUID.randomUUID().toString())
            );
        }

        Map<String, Object> catalogRequest = Map.of("lines", request.lines());
        JsonNode catalogResponse;
        try {
            catalogResponse = catalogClient.validateCheckout(catalogRequest);
        } catch (RestClientException exception) {
            throw CheckoutException.dependencyUnavailable("Catalog");
        }
        JsonNode data = catalogResponse == null ? null : catalogResponse.path("data");
        JsonNode lines = data == null ? null : data.path("lines");
        if (data == null || data.isMissingNode() || lines == null || !lines.isArray()
            || lines.size() != request.lines().size() || !data.path("valid").asBoolean(false)) {
            throw new OrderServiceException(
                ErrorCode.CHECKOUT_VALIDATION_FAILED,
                "One or more checkout lines are invalid",
                HttpStatus.UNPROCESSABLE_ENTITY
            );
        }

        Map<String, JsonNode> catalogLines = new HashMap<>();
        for (JsonNode line : lines) {
            String sku = line.path("sku").asText("");
            if (sku.isBlank() || !line.path("valid").asBoolean(false)
                || catalogLines.putIfAbsent(sku, line) != null) {
                throw invalidCatalogResponse();
            }
        }
        if (!catalogLines.keySet().equals(request.lines().stream()
            .map(line -> line.sku()).collect(Collectors.toSet()))) {
            throw invalidCatalogResponse();
        }

        List<UUID> sellerIds = request.lines().stream()
            .map(line -> {
                UUID catalogSellerId = uuidField(catalogLines.get(line.sku()), "sellerId");
                if (!catalogSellerId.equals(line.sellerId())) {
                    throw CheckoutException.validation(
                        "Seller does not match the catalog listing for SKU " + line.sku());
                }
                return catalogSellerId;
            })
            .distinct()
            .toList();
        JsonNode eligibility;
        try {
            eligibility = sellerClient.checkEligibility(sellerIds);
        } catch (RestClientException exception) {
            throw CheckoutException.dependencyUnavailable("Seller");
        }
        JsonNode eligibilityEntries = eligibility == null
            ? objectMapper.createArrayNode()
            : eligibility.path("data").path("sellers");
        if (eligibilityEntries.isMissingNode()) {
            eligibilityEntries = eligibility.path("data");
        }
        if (!eligibilityEntries.isArray() || eligibilityEntries.size() != sellerIds.size()) {
            throw invalidDownstreamResponse("Seller eligibility service returned an invalid response");
        }
        Set<UUID> checkedSellers = new HashSet<>();
        for (JsonNode entry : eligibilityEntries) {
            UUID sellerId = uuidField(entry, "sellerId");
            if (!sellerIds.contains(sellerId) || !checkedSellers.add(sellerId)) {
                throw invalidDownstreamResponse("Seller eligibility service returned an invalid response");
            }
            if (!entry.path("eligible").asBoolean(false)) {
                throw new OrderServiceException(
                    ErrorCode.SELLER_NOT_ELIGIBLE,
                    "One or more sellers are not eligible",
                    HttpStatus.UNPROCESSABLE_ENTITY
                );
            }
        }

        String addressJson;
        try {
            JsonNode addressResponse = userClient.getAddress(customerId, request.addressId());
            JsonNode address = addressResponse == null ? null : addressResponse.path("data");
            if (address == null || address.isMissingNode() || address.isNull() || !address.isObject()) {
                throw invalidDownstreamResponse("Address service returned an invalid address");
            }
            addressJson = objectMapper.writeValueAsString(address);
        } catch (RestClientException exception) {
            throw CheckoutException.dependencyUnavailable("Address");
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw invalidDownstreamResponse("Address service returned an invalid address");
        }

        if (customerEmail == null || customerEmail.isBlank() || customerEmail.length() > 320) {
            throw CheckoutException.validation("Customer email is required for the order receipt");
        }

        Instant now = Instant.now();
        UUID publicOrderId = UUID.randomUUID();
        String orderNumber = "ORD-" + now.atZone(java.time.ZoneOffset.UTC).getYear() + "-"
            + publicOrderId.toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        Order order = Order.builder()
            .publicId(publicOrderId)
            .orderNumber(orderNumber)
            .customerAuthUserId(customerId)
            .customerEmail(customerEmail)
            .currency("INR")
            .status(OrderStatus.PENDING)
            .itemCount(request.lines().stream().mapToInt(line -> line.quantity()).sum())
            .sellerCount((int) request.lines().stream().map(line -> line.sellerId()).distinct().count())
            .subtotalPaise(0L)
            .discountPaise(0L)
            .taxPaise(0L)
            .shippingPaise(0L)
            .grandTotalPaise(0L)
            .shippingAddressSnapshot(addressJson)
            .billingAddressSnapshot(addressJson)
            .idempotencyKey(idempotencyKey)
            .placedAt(now)
            .createdAt(now)
            .updatedAt(now)
            .build();

        order = orderRepository.save(order);

        Map<UUID, SellerOrder> sellerOrders = new LinkedHashMap<>();
        long subtotal = 0L;
        long tax = 0L;

        for (var checkoutLine : request.lines()) {
            JsonNode snapshot = catalogLines.get(checkoutLine.sku());
            JsonNode snapshotForSeller = snapshot;
            Instant nowForSeller = now;
            Order orderForSeller = order;
            UUID sellerId = uuidField(snapshot, "sellerId");

            SellerOrder sellerOrder = sellerOrders.computeIfAbsent(sellerId, id -> {
                String letter = String.valueOf((char) ('A' + sellerOrders.size()));
                FulfilmentType fulfilmentType = fulfilmentType(snapshotForSeller);
                SellerOrder created = SellerOrder.builder()
                    .order(orderForSeller)
                    .sellerOrderNumber("SO-" + nowForSeller.atZone(java.time.ZoneOffset.UTC).getYear()
                        + "-" + String.format("%06d", orderForSeller.getId()) + "-" + letter)
                    .sellerId(sellerId)
                    .sellerNameSnapshot(snapshotForSeller.path("sellerName").asText("Seller"))
                    .fulfilmentType(fulfilmentType)
                    .status(SellerOrderStatus.CREATED)
                    .subtotalPaise(0L)
                    .discountPaise(0L)
                    .taxPaise(0L)
                    .shippingPaise(0L)
                    .totalPaise(0L)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
                return sellerOrderRepository.save(created);
            });

            long unitPrice = snapshot.path("unitPricePaise").asLong(0L);
            if (unitPrice <= 0) {
                throw new OrderServiceException(
                    ErrorCode.CHECKOUT_VALIDATION_FAILED,
                    "Catalog returned an invalid price",
                    HttpStatus.UNPROCESSABLE_ENTITY
                );
            }
            int quantity = checkoutLine.quantity();
            int taxRateBps = snapshot.path("taxRateBps").asInt(0);
            if (taxRateBps < 0 || taxRateBps > 5_000) {
                throw invalidCatalogResponse();
            }
            long lineSubtotal;
            long lineTax;
            long lineTotal;
            try {
                lineSubtotal = Math.multiplyExact(unitPrice, quantity);
                lineTax = Math.floorDiv(
                    Math.addExact(Math.multiplyExact(lineSubtotal, taxRateBps), 5_000L),
                    10_000L);
                lineTotal = Math.addExact(lineSubtotal, lineTax);
                subtotal = Math.addExact(subtotal, lineSubtotal);
                tax = Math.addExact(tax, lineTax);
            } catch (ArithmeticException exception) {
                throw invalidCatalogResponse();
            }

            OrderItem item = OrderItem.builder()
                .order(order)
                .sellerOrder(sellerOrder)
                .productId(uuidField(snapshot, "productId"))
                .variantId(snapshot.path("variantId").isMissingNode() || snapshot.path("variantId").asText().isBlank()
                    ? null : UUID.fromString(snapshot.path("variantId").asText()))
                .sku(checkoutLine.sku())
                .productNameSnapshot(snapshot.path("productName").asText(checkoutLine.sku()))
                .variantNameSnapshot(snapshot.path("variantName").isMissingNode()
                    ? null : snapshot.path("variantName").asText())
                .imageKeySnapshot(snapshot.path("imageKey").isMissingNode()
                    ? null : snapshot.path("imageKey").asText())
                .sellerId(sellerId)
                .unitPricePaise(unitPrice)
                .mrpPaise(snapshot.path("mrpPaise").isMissingNode() ? null : snapshot.path("mrpPaise").asLong())
                .quantity(quantity)
                .discountPaise(0L)
                .taxRateBps(taxRateBps)
                .taxPaise(lineTax)
                .lineTotalPaise(lineTotal)
                .currency("INR")
                .status(ItemStatus.ORDERED)
                .createdAt(now)
                .updatedAt(now)
                .build();
            orderItemRepository.save(item);
            sellerOrder.getItems().add(item);

            try {
                sellerOrder.setSubtotalPaise(Math.addExact(sellerOrder.getSubtotalPaise(), lineSubtotal));
                sellerOrder.setTaxPaise(Math.addExact(sellerOrder.getTaxPaise(), lineTax));
                sellerOrder.setTotalPaise(Math.addExact(
                    Math.addExact(sellerOrder.getSubtotalPaise(), sellerOrder.getTaxPaise()),
                    sellerOrder.getShippingPaise()));
            } catch (ArithmeticException exception) {
                throw invalidCatalogResponse();
            }
            sellerOrderRepository.save(sellerOrder);
        }

        order.setSubtotalPaise(subtotal);
        order.setTaxPaise(tax);
        order.setShippingPaise(0L);
        try {
            order.setGrandTotalPaise(Math.addExact(subtotal, tax));
        } catch (ArithmeticException exception) {
            throw invalidCatalogResponse();
        }
        order.setItemCount(request.lines().stream().mapToInt(line -> line.quantity()).sum());
        order.setSellerCount(sellerOrders.size());
        order.setStatus(OrderStatus.PENDING);
        orderRepository.save(order);

        SagaState saga = SagaState.builder()
            .sagaType(SagaType.CHECKOUT)
            .orderId(order.getPublicId())
            .customerAuthUserId(customerId)
            .currentStep(SagaStep.ORDER_WRITTEN)
            .status(SagaStatus.IN_PROGRESS)
            .payload("{}")
            .attempts(0)
            .startedAt(now)
            .updatedAt(now)
            .build();
        sagaRepository.save(saga);

        OrderStatusHistory history = OrderStatusHistory.builder()
            .order(order)
            .fromStatus(null)
            .toStatus(OrderStatus.PENDING.name())
            .source(HistorySource.SYSTEM)
            .actorAuthUserId(customerId)
            .actorRole("CUSTOMER")
            .correlationId(idempotencyKey)
            .occurredAt(now)
            .build();
        orderStatusHistoryRepository.save(history);

        sagaOrchestrator.execute(saga.getSagaId());
        saga = sagaRepository.findBySagaId(saga.getSagaId())
            .orElseThrow(() -> new IllegalStateException("Checkout saga disappeared"));
        JsonNode sagaPayload;
        try {
            sagaPayload = objectMapper.readTree(saga.getPayload());
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw invalidDownstreamResponse("Checkout saga contains invalid payment data");
        }
        JsonNode payment = sagaPayload.path("payment");
        UUID paymentId = uuidField(payment, "paymentId");
        Instant reservationExpiresAt;
        try {
            reservationExpiresAt = Instant.parse(sagaPayload.path("expiresAt").asText(""));
        } catch (RuntimeException exception) {
            throw invalidDownstreamResponse("Checkout saga contains invalid reservation expiry");
        }
        order = orderRepository.findById(order.getId())
            .orElseThrow(() -> new IllegalStateException("Order disappeared during checkout"));

        OutboxEvent outbox = OutboxEvent.builder()
            .aggregateType("ORDER")
            .aggregateId(order.getPublicId().toString())
            .eventType("ORDER_CREATED")
            .topic("slicko.order.order.v1")
            .payload("{\"orderId\":\"" + order.getPublicId() + "\",\"orderNumber\":\""
                + order.getOrderNumber() + "\"}")
            .status(OutboxStatus.PENDING)
            .build();
        outboxEventRepository.save(outbox);

        List<CheckoutResponse.SellerOrderCheckoutResponse> sellerResponses =
            sellerOrders.values().stream().map(sellerOrder ->
                new CheckoutResponse.SellerOrderCheckoutResponse(
                    sellerOrder.getPublicId(),
                    sellerOrder.getSellerOrderNumber(),
                    sellerOrder.getSellerId(),
                    sellerOrder.getSellerNameSnapshot(),
                    sellerOrder.getFulfilmentType(),
                    sellerOrder.getStatus(),
                    sellerOrder.getTotalPaise()
                )
            ).toList();

        CheckoutResponse response = new CheckoutResponse(
            order.getPublicId(),
            order.getOrderNumber(),
            order.getStatus(),
            order.getCurrency(),
            order.getGrandTotalPaise(),
            reservationExpiresAt,
            new CheckoutResponse.PaymentResponse(
                paymentId,
                payment.path("gateway").asText("RAZORPAY"),
                payment.path("gatewayOrderId").asText(),
                payment.path("amountPaise").asLong(order.getGrandTotalPaise()),
                payment.path("currency").asText("INR"),
                payment.path("checkoutKey").asText()
            ),
            sellerResponses
        );

        ApiResponse<CheckoutResponse> apiResponse = new ApiResponse<>(
            response,
            new ApiResponse.Meta(UUID.randomUUID().toString())
        );
        idempotencyService.store(
            customerId,
            idempotencyKey,
            request,
            201,
            apiResponse,
            order.getPublicId()
        );
        return apiResponse;
    }

    private UUID uuidField(JsonNode node, String field) {
        try {
            String value = node == null ? "" : node.path(field).asText("");
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw invalidDownstreamResponse("Downstream response is missing a valid " + field);
        }
    }

    private FulfilmentType fulfilmentType(JsonNode line) {
        try {
            return FulfilmentType.valueOf(line.path("fulfilmentType").asText(""));
        } catch (IllegalArgumentException exception) {
            throw invalidCatalogResponse();
        }
    }

    private OrderServiceException invalidCatalogResponse() {
        return new OrderServiceException(
            ErrorCode.CHECKOUT_VALIDATION_FAILED,
            "Catalog returned invalid checkout data",
            HttpStatus.UNPROCESSABLE_ENTITY
        );
    }

    private OrderServiceException invalidDownstreamResponse(String message) {
        return new OrderServiceException(
            ErrorCode.DOWNSTREAM_SERVICE_UNAVAILABLE,
            message,
            HttpStatus.SERVICE_UNAVAILABLE
        );
    }

}
