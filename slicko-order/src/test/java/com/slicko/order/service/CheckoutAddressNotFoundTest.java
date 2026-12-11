package com.slicko.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.ErrorCode;
import com.slicko.order.client.CatalogClient;
import com.slicko.order.client.SellerClient;
import com.slicko.order.client.UserClient;
import com.slicko.order.dto.request.CheckoutLineRequest;
import com.slicko.order.dto.request.CheckoutRequest;
import com.slicko.order.exception.OrderServiceException;
import com.slicko.order.repository.OrderItemRepository;
import com.slicko.order.repository.OrderRepository;
import com.slicko.order.repository.OrderStatusHistoryRepository;
import com.slicko.order.repository.OutboxEventRepository;
import com.slicko.order.repository.SagaRepository;
import com.slicko.order.repository.SellerOrderRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

/**
 * A checkout with an address that does not belong to the customer must fail with a 4xx
 * business error. Before this fix the user-service 404 was caught as a generic client
 * error and returned HTTP 503 UPSTREAM_UNAVAILABLE.
 */
class CheckoutAddressNotFoundTest {

    private static final String KEY = "address-test-key";
    private UUID customerId;
    private UUID sellerId;
    private CheckoutRequest request;
    private UserClient userClient;
    private CheckoutService service;

    @BeforeEach
    void setUp() throws Exception {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        customerId = UUID.randomUUID();
        sellerId = UUID.randomUUID();
        request = new CheckoutRequest(
                UUID.randomUUID(),
                List.of(new CheckoutLineRequest("ADDR-SKU-1", 1, sellerId)),
                CheckoutRequest.PaymentMethod.RAZORPAY);

        IdempotencyService idempotencyService = mock(IdempotencyService.class);
        when(idempotencyService.findReplay(any(), any(), any())).thenReturn(Optional.empty());

        CatalogClient catalogClient = mock(CatalogClient.class);
        when(catalogClient.validateCheckout(any())).thenReturn(mapper.readTree("""
                {"data":{"valid":true,"lines":[{"sku":"ADDR-SKU-1","valid":true,
                "sellerId":"%s","unitPricePaise":10000,"productId":"%s",
                "fulfilmentType":"SELLER_FULFILLED","taxRateBps":1200}]}}
                """.formatted(sellerId, UUID.randomUUID())));

        SellerClient sellerClient = mock(SellerClient.class);
        when(sellerClient.checkEligibility(any())).thenReturn(mapper.readTree("""
                {"data":{"sellers":[{"sellerId":"%s","eligible":true}]}}
                """.formatted(sellerId)));

        userClient = mock(UserClient.class);
        when(userClient.getAddress(any(), any())).thenThrow(
                HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found",
                        HttpHeaders.EMPTY, new byte[0], null));

        service = new CheckoutService(
                mock(CheckoutValidator.class),
                idempotencyService,
                mock(SagaOrchestrator.class),
                catalogClient,
                userClient,
                sellerClient,
                mock(OrderRepository.class),
                mock(SellerOrderRepository.class),
                mock(OrderItemRepository.class),
                mock(SagaRepository.class),
                mock(OrderStatusHistoryRepository.class),
                mock(OutboxEventRepository.class),
                mapper);
        service.setSelf(service);
    }

    @Test
    void unknownAddressReturnsNotFoundNotServerError() {
        assertThatThrownBy(() -> service.checkout(request, KEY, customerId, "customer@example.com"))
                .isInstanceOf(OrderServiceException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.NOT_FOUND)
                .hasMessageContaining("Address not found");
    }
}
