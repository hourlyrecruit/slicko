package com.slicko.gateway.config;

import java.util.ArrayList;
import java.util.Arrays;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.server.SecurityWebFilterChain;
import com.slicko.gateway.web.GatewaySecurityExceptionHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebFluxSecurity
public class GatewaySecurityConfig {

    @Value("${PORTAL_ORIGINS:http://localhost:4200,http://localhost:4201,http://localhost:4202, http://localhost:5173}")
    private String portalOrigins;

    @Bean
    SecurityWebFilterChain chain(ServerHttpSecurity http) {
        return http
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .authorizeExchange(ex -> ex
                .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                // Actuator is blocked publicly by BlockedPathGlobalFilter (404); allow for management plane.
                .pathMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                .pathMatchers("/fallback").permitAll()
                // Public catalogue browsing.
                .pathMatchers(HttpMethod.GET, "/api/v1/products/**", "/api/v1/categories/**", "/api/v1/brands/**").permitAll()
                // Auth public endpoints.
                .pathMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
                        "/api/v1/auth/refresh", "/api/v1/auth/password/**", "/api/v1/auth/verify/**").permitAll()
                // Provider webhook: verified by signature inside Payment.
                .pathMatchers(HttpMethod.POST, "/api/v1/webhooks/razorpay").permitAll()
                // Admin surface: staff only.
                .pathMatchers("/api/v1/admin/**").hasAnyRole("SUPER_ADMIN", "ADMIN", "SUPPORT")
                // Seller mutations surface: seller role.
                .pathMatchers("/api/v1/seller/**").hasRole("SELLER")
                // Inventory: seller or admin.
                .pathMatchers("/api/v1/inventory/**").hasAnyRole("SELLER", "ADMIN")
                // Internal endpoints are never exposed.
                .pathMatchers("/internal/**").denyAll()
                .anyExchange().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(
                new ReactiveJwtAuthenticationConverterAdapter(converter()))))
            .exceptionHandling(e -> {
                GatewaySecurityExceptionHandler h = new GatewaySecurityExceptionHandler();
                e.authenticationEntryPoint(h).accessDeniedHandler(h);
            })
            .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.asList(portalOrigins.split(",")));
        config.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "X-Correlation-Id", "Idempotency-Key", "Accept"));
        config.setExposedHeaders(Arrays.asList("X-Correlation-Id", "Retry-After"));
        config.setAllowCredentials(true);
        config.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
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
