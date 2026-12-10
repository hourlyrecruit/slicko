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

/** Outbound calls to the Seller service: seller identity and eligibility (shipping-service.md s8). */
@Component
public class SellerClient {
    private final RestClient rest;

    public SellerClient(@Qualifier("sellerRestClient") RestClient rest) { this.rest = rest; }

    /** Resolves the caller's seller (sellerId is never taken from a request body). */
    public SellerEligibility resolve(UUID authUserId) {
        try {
            DataEnvelope<SellerEligibility> env = rest.get()
                    .uri("/internal/v1/sellers/by-user/{id}/eligibility", authUserId)
                    .retrieve().body(new ParameterizedTypeReference<DataEnvelope<SellerEligibility>>() {});
            if (env == null || env.data() == null || env.data().sellerId() == null) {
                throw new ShippingException(ShippingErrorCode.FORBIDDEN, "Caller is not a seller");
            }
            return env.data();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ShippingException(ShippingErrorCode.FORBIDDEN, "Caller is not a seller");
        } catch (RestClientException e) {
            throw new ShippingException(ShippingErrorCode.UPSTREAM_UNAVAILABLE, "Seller service is unavailable");
        }
    }

    /** A suspended or unapproved seller cannot create or advance shipments. */
    public SellerEligibility requireEligible(UUID authUserId) {
        SellerEligibility s = resolve(authUserId);
        if (!s.eligible()) throw new ShippingException(ShippingErrorCode.FORBIDDEN, "Seller is not eligible to ship");
        return s;
    }
}
