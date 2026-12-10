package com.slicko.shipping.client;

import com.slicko.shipping.exception.ShippingErrorCode;
import com.slicko.shipping.exception.ShippingException;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Outbound calls to the Order service (shipping-service.md s8). Failure rejects the shipment action. */
@Component
public class OrderClient {
    private final RestClient rest;

    public OrderClient(@Qualifier("orderRestClient") RestClient rest) { this.rest = rest; }

    /** Seller-order fulfilment type and snapshot for shipment creation (SC-14). */
    public SellerOrderSnapshot getSellerOrder(UUID sellerOrderId) {
        try {
            DataEnvelope<SellerOrderSnapshot> env = rest.get()
                    .uri("/internal/v1/orders/seller-orders/{id}", sellerOrderId)
                    .retrieve().body(new ParameterizedTypeReference<DataEnvelope<SellerOrderSnapshot>>() {});
            if (env == null || env.data() == null) {
                throw new ShippingException(ShippingErrorCode.SELLER_ORDER_NOT_FOUND, "Seller order not found");
            }
            return env.data();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ShippingException(ShippingErrorCode.SELLER_ORDER_NOT_FOUND, "Seller order not found");
        } catch (RestClientException e) {
            throw new ShippingException(ShippingErrorCode.UPSTREAM_UNAVAILABLE, "Order service is unavailable");
        }
    }

    /**
     * Order detail through the Order service's own ownership rules, using the caller's forwarded token:
     * the order's owner (or an operator, via the admin path) gets the order; anyone else gets 404.
     */
    public OrderView getOrderForCaller(UUID orderId, boolean operator) {
        try {
            DataEnvelope<OrderView> env = rest.get()
                    .uri(operator ? "/api/v1/admin/orders/{id}" : "/api/v1/orders/{id}", orderId)
                    .retrieve().body(new ParameterizedTypeReference<DataEnvelope<OrderView>>() {});
            if (env == null || env.data() == null) throw new ShippingException(ShippingErrorCode.NOT_FOUND, "Order not found");
            return env.data();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ShippingException(ShippingErrorCode.NOT_FOUND, "Order not found");
        } catch (HttpClientErrorException.Forbidden e) {
            throw new ShippingException(ShippingErrorCode.NOT_FOUND, "Order not found");
        } catch (RestClientException e) {
            throw new ShippingException(ShippingErrorCode.UPSTREAM_UNAVAILABLE, "Order service is unavailable");
        }
    }
}
