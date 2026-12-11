package com.slicko.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Authorisation checks for the shared internal filter:
 * caller header alone must fail, the service token alone must not grant
 * business permissions, and a forwarded customer JWT must keep its identity.
 */
class InternalServiceAuthenticationFilterTest {

    private static final String TOKEN = "test-internal-token-0123456789abcdef";

    private InternalServiceAuthenticationFilter filter;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new InternalServiceAuthenticationFilter(TOKEN, "slicko-order,slicko-payment", testMapper());
        chain = mock(FilterChain.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/internal/v1/things");
        req.setRequestURI("/internal/v1/things");
        return req;
    }

    private static ObjectMapper testMapper() {
        return new ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private void customerContext() {
        Jwt jwt = Jwt.withTokenValue("customer-token")
                .header("alg", "none")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("CUSTOMER"))
                .claim("permissions", List.of("product:read"))
                .build();
        List<GrantedAuthority> auths = List.of(
                new SimpleGrantedAuthority("ROLE_CUSTOMER"),
                new SimpleGrantedAuthority("product:read"));
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, auths, jwt.getSubject()));
    }

    @Test
    void callerHeaderAloneIsRejected() throws Exception {
        customerContext();
        MockHttpServletRequest req = request();
        req.addHeader("X-Caller-Service", "slicko-order");
        // no X-Internal-Service-Token
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(401);
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void wrongTokenIsRejected() throws Exception {
        customerContext();
        MockHttpServletRequest req = request();
        req.addHeader("X-Caller-Service", "slicko-order");
        req.addHeader("X-Internal-Service-Token", "wrong-token-wrong-token-wrong-token-12");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(401);
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void unlistedCallerIsRejected() throws Exception {
        customerContext();
        MockHttpServletRequest req = request();
        req.addHeader("X-Caller-Service", "evil-service");
        req.addHeader("X-Internal-Service-Token", TOKEN);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(403);
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void validTokenWithCustomerJwtKeepsCustomerIdentity() throws Exception {
        customerContext();
        Authentication before = SecurityContextHolder.getContext().getAuthentication();
        MockHttpServletRequest req = request();
        req.addHeader("X-Caller-Service", "slicko-order");
        req.addHeader("X-Internal-Service-Token", TOKEN);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(any(), any());
        Authentication after = SecurityContextHolder.getContext().getAuthentication();
        assertThat(after).isSameAs(before);
        assertThat(after.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_CUSTOMER", "product:read");
    }

    @Test
    void serviceTokenAloneGrantsNoBusinessPermissions() throws Exception {
        // No customer token in context (scheduled job path).
        MockHttpServletRequest req = request();
        req.addHeader("X-Caller-Service", "slicko-order");
        req.addHeader("X-Internal-Service-Token", TOKEN);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(any(), any());
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getAuthorities()).isEmpty();
        assertThat(auth.getName()).isEqualTo("service:slicko-order");
    }

    @Test
    void shortConfiguredTokenFailsClosed() throws Exception {
        InternalServiceAuthenticationFilter weak =
                new InternalServiceAuthenticationFilter("short", "slicko-order", testMapper());
        MockHttpServletRequest req = request();
        req.addHeader("X-Caller-Service", "slicko-order");
        req.addHeader("X-Internal-Service-Token", "short");
        MockHttpServletResponse res = new MockHttpServletResponse();

        weak.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(401);
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void nonInternalPathIsNotFiltered() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/products");
        req.setRequestURI("/api/v1/products");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(any(), any());
    }
}
