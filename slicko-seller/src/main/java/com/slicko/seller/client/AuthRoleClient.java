package com.slicko.seller.client;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Best-effort call to the Auth service to revoke the SELLER role at once.
 * A failure is logged and NOT propagated: the SELLER_SUSPENDED event is the reliable path.
 */
@Component
public class AuthRoleClient {

    private static final Logger log = LoggerFactory.getLogger(AuthRoleClient.class);

    private final RestClient restClient;
    private final String authBaseUrl;

    public AuthRoleClient(@Value("${slicko.services.auth-url:}") String authBaseUrl) {
        this.restClient = RestClient.create();
        this.authBaseUrl = authBaseUrl;
    }

    public void revokeSellerRole(UUID authUserId) {
        if (authBaseUrl == null || authBaseUrl.isBlank() || authUserId == null) return;
        try {
            restClient.post()
                    .uri(authBaseUrl + "/internal/v1/auth/users/{id}/roles/revoke", authUserId)
                    .header("X-Caller-Service", "seller-service")
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException ex) {
            log.warn("Auth role revocation failed for {}; the seller event remains the reliable path",
                    authUserId, ex);
        }
    }
}
