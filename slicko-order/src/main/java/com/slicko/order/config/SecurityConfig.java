package com.slicko.order.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
        HttpSecurity http
    ) throws Exception {

        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth

                .requestMatchers(
                    "/actuator/health",
                    "/actuator/info",
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html"
                ).permitAll()

                // Customer APIs
                .requestMatchers(
                    HttpMethod.POST,
                    "/api/v1/checkout"
                ).hasRole("CUSTOMER")

                .requestMatchers(
                    "/api/v1/orders/**"
                ).hasRole("CUSTOMER")

                // Seller APIs
                .requestMatchers(
                    "/api/v1/seller-orders/**"
                ).hasRole("SELLER")

                // Admin read permission
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/v1/admin/**"
                ).hasAuthority("order.read.all")

                // Admin write permission
                .requestMatchers(
                    HttpMethod.POST,
                    "/api/v1/admin/**"
                ).hasAuthority("order.cancel.any")

                // Internal APIs require authentication.
                // Caller allowlist validation is handled separately.
                .requestMatchers(
                    "/internal/v1/**"
                ).authenticated()

                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(
                    jwtAuthenticationConverter()
                ))
            );

        return http.build();
    }

    @Bean
    public Converter<Jwt, ? extends AbstractAuthenticationToken>
    jwtAuthenticationConverter() {

        return jwt -> {
            Collection<SimpleGrantedAuthority> authorities =
                new ArrayList<>();

            List<String> roles = jwt.getClaimAsStringList("roles");

            if (roles != null) {
                roles.forEach(role ->
                    authorities.add(
                        new SimpleGrantedAuthority("ROLE_" + role)
                    )
                );
            }

            List<String> permissions =
                jwt.getClaimAsStringList("permissions");

            if (permissions != null) {
                permissions.forEach(permission ->
                    authorities.add(
                        new SimpleGrantedAuthority(permission)
                    )
                );
            }

            return new JwtAuthenticationToken(
                jwt,
                authorities,
                jwt.getSubject()
            );
        };
    }
}
