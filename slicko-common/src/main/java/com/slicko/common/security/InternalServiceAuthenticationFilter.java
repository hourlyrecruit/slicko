package com.slicko.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.ApiError;
import com.slicko.common.error.CorrelationIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticate service-to-service calls to {@code /internal/**}.
 *
 * <p>Three checks, in order. The order matters: the Spring Security chain
 * (JWT validation, {@code authenticated()}) runs before this filter, so a
 * request with a bad or missing bearer token is already rejected with 401.
 * <ol>
 *   <li><b>Service token</b> — the {@code X-Internal-Service-Token} header must
 *       equal the shared secret from {@code INTERNAL_SERVICE_TOKEN} (constant-time
 *       compare, at least 32 characters). {@code X-Caller-Service} alone is
 *       never trusted; it is only an identity claim checked after the token.</li>
 *   <li><b>Caller allowlist</b> — {@code X-Caller-Service} must be in
 *       {@code slicko.internal.allowed-callers}.</li>
 *   <li><b>User context</b> — a request that carries a user JWT must keep that
 *       JWT's subject, roles, and permissions as the authentication. A request
 *       with no user JWT is given a bare {@code SERVICE} authentication with
 *       <em>no</em> roles and <em>no</em> permissions, so the service identity
 *       cannot pass any {@code @PreAuthorize} or role check. It only proves
 *       "a trusted service called", never "this user may do this".</li>
 * </ol>
 *
 * <p>When {@code INTERNAL_SERVICE_TOKEN} is unset or too short the filter is
 * fail-closed: every internal call is rejected. Token values are never logged.
 */
public class InternalServiceAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(InternalServiceAuthenticationFilter.class);

    public static final String TOKEN_HEADER = "X-Internal-Service-Token";
    public static final String CALLER_HEADER = "X-Caller-Service";
    public static final String PREFIX = "/internal/";

    /** Authority marker for a verified service call; carries no business permission. */
    public static final String SERVICE_AUTHORITY = "ROLE_SERVICE";

    private static final int MIN_TOKEN_LENGTH = 32;

    private final String internalToken;
    private final Set<String> allowedCallers;
    private final ObjectMapper objectMapper;

    public InternalServiceAuthenticationFilter(
            @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken,
            @Value("${slicko.internal.allowed-callers:slicko-order,slicko-payment,slicko-auth,slicko-catalog,slicko-inventory,slicko-cart,slicko-commission,slicko-shipping,slicko-seller,slicko-gateway}") String allowedCallersCsv,
            ObjectMapper objectMapper) {
        this.internalToken = internalToken == null ? "" : internalToken;
        this.allowedCallers = Arrays.stream(allowedCallersCsv.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if (!tokenMatches(request.getHeader(TOKEN_HEADER))) {
            log.warn("Rejected internal call to {}: service token check failed", request.getRequestURI());
            writeError(request, response, 401, "UNAUTHENTICATED", "Internal service authentication failed");
            return;
        }

        String caller = request.getHeader(CALLER_HEADER);
        if (caller == null || !allowedCallers.contains(caller)) {
            log.warn("Rejected internal call to {} from caller {}", request.getRequestURI(), caller);
            writeError(request, response, 403, "FORBIDDEN", "Calling service is not authorized");
            return;
        }

        // Keep the original customer identity when the call carries a user JWT.
        // The SecurityContext already holds it (set by the resource-server
        // filter). Add nothing: no extra roles, no extra permissions.
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (!(current instanceof JwtAuthenticationToken)) {
            // Trusted service call with no user token (scheduled jobs, service
            // tokens). Grant the SERVICE marker only — no roles, no permissions —
            // so @PreAuthorize and ownership checks still apply on top.
            Jwt servicePrincipal = Jwt.withTokenValue("service")
                    .header("alg", "none")
                    .subject("service:" + caller)
                    .claim("roles", List.of("SERVICE"))
                    .build();
            Authentication serviceAuth = new JwtAuthenticationToken(servicePrincipal,
                    List.of(), servicePrincipal.getSubject());
            SecurityContextHolder.getContext().setAuthentication(serviceAuth);
        }
        // current is a JwtAuthenticationToken: leave it untouched so downstream
        // subject/role/permission checks see the real customer or seller.

        chain.doFilter(request, response);
    }

    private boolean tokenMatches(String supplied) {
        if (internalToken.length() < MIN_TOKEN_LENGTH || supplied == null) {
            return false;
        }
        return MessageDigest.isEqual(
                internalToken.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8));
    }

    private void writeError(HttpServletRequest request, HttpServletResponse response,
                            int status, String code, String message) throws IOException {
        ApiError error = new ApiError(Instant.now(), status, code, message,
                request.getRequestURI(), MDC.get(CorrelationIdFilter.MDC_KEY), List.of());
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
