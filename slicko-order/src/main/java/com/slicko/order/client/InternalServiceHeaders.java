package com.slicko.order.client;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Headers for order-to-service internal calls.
 *
 * <p>Every call carries three proofs, none of which is trusted alone:
 * <ul>
 *   <li>the forwarded customer JWT, when the call runs in a customer request
 *       context, so downstream ownership and permission checks still see
 *       the real user;</li>
 *   <li>the shared service token {@code X-Internal-Service-Token} from
 *       {@code INTERNAL_SERVICE_TOKEN}, which proves a trusted service is
 *       calling;</li>
 *   <li>{@code X-Caller-Service} (this service's name) and {@code X-Correlation-Id}
 *       for the allowlist and tracing.</li>
 * </ul>
 * Scheduled work (saga recovery) has no customer token; it still sends the
 * service token and caller headers. The receiving service then authenticates
 * it as a bare service identity with no business permissions.
 */
@Component
public class InternalServiceHeaders {

    public static final String TOKEN_HEADER = "X-Internal-Service-Token";

    private final String callerService;
    private final String internalToken;

    public InternalServiceHeaders(
            @Value("${spring.application.name:order-service}") String callerService,
            @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken) {
        this.callerService = callerService;
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    public void apply(HttpHeaders headers) {
        String correlationId = MDC.get("correlationId");

        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }

        headers.set("X-Caller-Service", callerService);
        headers.set("X-Correlation-Id", correlationId);

        if (!internalToken.isBlank()) {
            headers.set(TOKEN_HEADER, internalToken);
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            headers.setBearerAuth(jwt.getToken().getTokenValue());
        }
    }

    public void applyWithIdempotencyKey(
        HttpHeaders headers,
        String idempotencyKey
    ) {
        apply(headers);
        headers.set("Idempotency-Key", idempotencyKey);
    }
}
