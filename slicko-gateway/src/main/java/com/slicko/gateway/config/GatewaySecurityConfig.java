package com.slicko.gateway.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Edge security: validates JWT signature/expiry and applies coarse route authorisation.
 * Fine-grained permissions and ownership are enforced again inside each service.
 * /api/v1/admin/** needs a staff role here; SUPPORT is allowed at the edge and restricted
 * per-service by permission.
 */
@Configuration
@EnableWebFluxSecurity
public class GatewaySecurityConfig {

    @Bean
    SecurityWebFilterChain chain(ServerHttpSecurity http) {
        return http
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .authorizeExchange(ex -> ex
                .pathMatchers("/actuator/health/**", "/actuator/info", "/fallback/**").permitAll()
                .pathMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh",
                        "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password", "/api/v1/auth/verify-email")
                    .permitAll()
                // Public catalogue browsing (only ACTIVE products of approved sellers are returned).
                .pathMatchers(HttpMethod.GET, "/api/v1/products/**", "/api/v1/categories/**", "/api/v1/brands/**")
                    .permitAll()
                // Provider webhook: authenticated by signature inside Payment, not by a user token.
                .pathMatchers(HttpMethod.POST, "/api/v1/webhooks/razorpay").permitAll()
                .pathMatchers("/api/v1/admin/**").hasAnyRole("SUPER_ADMIN", "ADMIN", "SUPPORT")
                .pathMatchers("/internal/**").denyAll()          // internal endpoints are never exposed
                .anyExchange().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(
                new ReactiveJwtAuthenticationConverterAdapter(converter()))))
            .build();
    }

    private JwtAuthenticationConverter converter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<GrantedAuthority> out = new ArrayList<>();
            List<String> roles = jwt.getClaimAsStringList("roles");
            if (roles != null) roles.forEach(r -> out.add(new SimpleGrantedAuthority("ROLE_" + r)));
            List<String> perms = jwt.getClaimAsStringList("permissions");
            if (perms != null) perms.forEach(p -> out.add(new SimpleGrantedAuthority(p)));
            return out;
        });
        return c;
    }
}
