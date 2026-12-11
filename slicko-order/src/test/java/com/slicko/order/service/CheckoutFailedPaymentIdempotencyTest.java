package com.slicko.order.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.ApiError;
import com.slicko.common.error.ErrorCode;
import com.slicko.order.client.CatalogClient;
import com.slicko.order.client.SellerClient;
import com.slicko.order.client.UserClient;
import com.slicko.order.dto.request.CheckoutLineRequest;
import com.slicko.order.dto.request.CheckoutRequest;
import com.slicko.order.entity.Order;
import com.slicko.order.entity.SagaState;
import com.slicko.order.enums.OrderStatus;
import com.slicko.order.enums.SagaStatus;
import com.slicko.order.enums.SagaStep;
import com.slicko.order.exception.OrderServiceException;
import com.slicko.order.repository.OrderItemRepository;
import com.slicko.order.repository.OrderRepository;
import com.slicko.order.repository.OrderStatusHistoryRepository;
import com.slicko.order.repository.OutboxEventRepository;
import com.slicko.order.repository.SagaRepository;
import com.slicko.order.repository.SellerOrderRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Regression test for the live-run defect: a checkout whose payment step
 * failed (saga compensated, order CANCELLED) stored no idempotency record,
 * so a duplicate checkout with the same Idempotency-Key wrote a second order.
 *
 * Intended behavior: the failed attempt is stored under the key. A retry
 * with the same key and body replays the same error and creates no order.
 */
class CheckoutFailedPaymentIdempotencyTest {

    private static final String KEY = "live-duplicate-key";
    private static final String PAYMENT_ERROR =
            "Payment gateway credentials are not configured";

    private UUID customerId;
    private CheckoutRequest request;
    private ObjectMapper objectMapper;

    private CheckoutService checkoutService;
    private IdempotencyService idempotencyService;
    private SagaOrchestrator sagaOrchestrator;
    private OrderRepository orderRepository;
    private SagaRepository sagaRepository;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        customerId = UUID.randomUUID();
        request = new CheckoutRequest(
                UUID.randomUUID(),
                List.of(new CheckoutLineRequest(
                        "LIVECHECK-SKU-RED", 2, UUID.randomUUID())),
                CheckoutRequest.PaymentMethod.RAZORPAY);

        CheckoutValidator validator = mock(CheckoutValidator.class);
        idempotencyService = mock(IdempotencyService.class);
        sagaOrchestrator = mock(SagaOrchestrator.class);
        orderRepository = mock(OrderRepository.class);
        sagaRepository = mock(SagaRepository.class);

        checkoutService = new CheckoutService(
                validator,
                idempotencyService,
                sagaOrchestrator,
                mock(CatalogClient.class),
                mock(UserClient.class),
                mock(SellerClient.class),
                orderRepository,
                mock(SellerOrderRepository.class),
                mock(OrderItemRepository.class),
                sagaRepository,
                mock(OrderStatusHistoryRepository.class),
                mock(OutboxEventRepository.class),
                objectMapper);
        checkoutService.setSelf(checkoutService);
    }

    @Test
    void failedPaymentStoresFailureAndDuplicateReplaysItWithoutSecondOrder() throws Exception {
        UUID sagaId = UUID.randomUUID();
        UUID orderPublicId = UUID.randomUUID();

        SagaState compensated = SagaState.builder()
                .sagaId(sagaId)
                .orderId(orderPublicId)
                .customerAuthUserId(customerId)
                .currentStep(SagaStep.COMPENSATED)
                .status(SagaStatus.COMPENSATED)
                .lastError(PAYMENT_ERROR)
                .attempts(1)
                .startedAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        Order cancelled = Order.builder()
                .publicId(orderPublicId)
                .orderNumber("ORD-2026-TEST0000001")
                .customerAuthUserId(customerId)
                .customerEmail("customer@example.com")
                .status(OrderStatus.CANCELLED)
                .build();

        // First attempt: no stored record yet, write phase runs, saga fails
        // at payment and compensates, finish phase stores the failure.
        when(idempotencyService.findReplay(customerId, KEY, request))
                .thenReturn(Optional.empty());

        CheckoutService service = spy(checkoutService);
        service.setSelf(service);
        doReturn(sagaId).when(service).writeOrder(request, KEY, customerId, "customer@example.com");
        doThrow(new OrderServiceException(ErrorCode.UPSTREAM_UNAVAILABLE, PAYMENT_ERROR))
                .when(sagaOrchestrator).execute(sagaId);
        when(sagaRepository.findBySagaId(sagaId)).thenReturn(Optional.of(compensated));
        when(orderRepository.findByPublicId(orderPublicId)).thenReturn(Optional.of(cancelled));

        assertThatThrownBy(() -> service.checkout(
                        request, KEY, customerId, "customer@example.com"))
                .isInstanceOf(OrderServiceException.class)
                .hasMessage(PAYMENT_ERROR);

        // The failure is stored under the key with the cancelled order id.
        verify(idempotencyService).storeFailure(
                eq(customerId), eq(KEY), eq(request),
                eq(ErrorCode.UPSTREAM_UNAVAILABLE.status().value()),
                argThat(body -> body instanceof ApiError error
                        && error.code().equals("UPSTREAM_UNAVAILABLE")
                        && error.message().equals(PAYMENT_ERROR)),
                eq(orderPublicId));

        // Duplicate checkout with the same key: replay throws the stored
        // error and never writes a second order.
        JsonNode storedError = objectMapper.valueToTree(new ApiError(
                Instant.now(), ErrorCode.UPSTREAM_UNAVAILABLE.status().value(),
                "UPSTREAM_UNAVAILABLE", PAYMENT_ERROR,
                "/api/v1/checkout", null, List.of()));
        when(idempotencyService.findReplay(customerId, KEY, request))
                .thenReturn(Optional.of(new IdempotencyService.ReplayResult(
                        ErrorCode.UPSTREAM_UNAVAILABLE.status().value(),
                        storedError, orderPublicId)));

        int writeOrderCallsBefore = mockingDetails(service).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("writeOrder"))
                .mapToInt(i -> 1).sum();

        assertThatThrownBy(() -> service.checkout(
                        request, KEY, customerId, "customer@example.com"))
                .isInstanceOf(OrderServiceException.class)
                .hasMessage(PAYMENT_ERROR)
                .extracting(e -> ((OrderServiceException) e).code())
                .isEqualTo(ErrorCode.UPSTREAM_UNAVAILABLE);

        int writeOrderCallsAfter = mockingDetails(service).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("writeOrder"))
                .mapToInt(i -> 1).sum();
        assertThat(writeOrderCallsAfter).isEqualTo(writeOrderCallsBefore);
    }
}
