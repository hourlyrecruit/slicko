package com.slicko.order.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Component
public class AuthClient {

    private final RestClient restClient;
    private final InternalServiceHeaders headers;

    public AuthClient(
        @Qualifier("authRestClient") RestClient restClient,
        InternalServiceHeaders headers
    ) {
        this.restClient = restClient;
        this.headers = headers;
    }

    public String getUserIdentity(
        UUID userId,
        String bearerToken
    ) {
        return restClient.get()
            .uri("/internal/v1/auth/users/{id}", userId)
            .headers(httpHeaders -> {
                headers.apply(httpHeaders);
                httpHeaders.set(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer " + bearerToken
                );
            })
            .retrieve()
            .body(String.class);
    }
}
