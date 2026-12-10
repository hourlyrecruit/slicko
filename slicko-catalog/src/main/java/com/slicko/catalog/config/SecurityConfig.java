
package com.slicko.catalog.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
        HttpSecurity http) throws Exception {

        return http

            // REST API does not use browser sessions.
            .csrf(AbstractHttpConfigurer::disable)

            // Stateless JWT authentication.
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )

            // API authorization rules.
            .authorizeHttpRequests(auth -> auth

                // Swagger and API documentation.
                .requestMatchers(
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**"
                ).permitAll()

                // Health check.
                .requestMatchers(
                    "/actuator/health",
                    "/error"
                ).permitAll()

                // Public product browsing APIs.
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/v1/products",
                    "/api/v1/products/*",
                    "/api/v1/products/slug/*",
                    "/api/v1/products/search",
                    "/api/v1/categories",
                    "/api/v1/categories/**",
                    "/api/v1/brands",
                    "/api/v1/brands/**"
                ).permitAll()

                // Admin product moderation.
                .requestMatchers("/api/v1/admin/products/**")
                .hasAuthority("product.moderate")

                // Admin category and brand management.
                .requestMatchers(
                    "/api/v1/admin/categories/**",
                    "/api/v1/admin/brands/**"
                ).hasAuthority("catalog.manage")

                // Internal service-to-service APIs.
                .requestMatchers("/internal/v1/**")
                .hasAuthority("SCOPE_catalog.internal")

                // Seller APIs require authentication.
                .requestMatchers("/api/v1/seller/**")
                .authenticated()

                // Every other API requires authentication.
                .anyRequest().authenticated()
            )

            // JWT authentication.
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(Customizer.withDefaults())
            )

            // Disable HTTP Basic and form login.
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)

            .build();
    }
}
