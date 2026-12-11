package com.slicko.catalog.config;

import com.slicko.common.security.InternalServiceAuthenticationFilter;
import com.slicko.common.security.SlickoJwtConverter;
import com.slicko.common.security.SlickoSecurityExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, InternalServiceAuthenticationFilter internalFilter) throws Exception {
        SlickoSecurityExceptionHandler handler = new SlickoSecurityExceptionHandler();
        return http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**"
                ).permitAll()
                .requestMatchers(
                    "/actuator/health",
                    "/actuator/health/**",
                    "/actuator/info",
                    "/actuator/prometheus",
                    "/error"
                ).permitAll()
                .requestMatchers(HttpMethod.GET,
                    "/api/v1/products",
                    "/api/v1/products/*",
                    "/api/v1/products/slug/*",
                    "/api/v1/products/search",
                    "/api/v1/categories",
                    "/api/v1/categories/**",
                    "/api/v1/brands",
                    "/api/v1/brands/**"
                ).permitAll()
                .requestMatchers("/api/v1/admin/products/**")
                    .hasAuthority("product.moderate")
                .requestMatchers(
                    "/api/v1/admin/categories/**",
                    "/api/v1/admin/brands/**"
                ).hasAuthority("catalog.manage")
                .requestMatchers("/internal/v1/**")
                    .authenticated()
                .requestMatchers("/api/v1/seller/**")
                    .authenticated()
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(new SlickoJwtConverter())))
            .addFilterAfter(internalFilter, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .exceptionHandling(e -> {
                e.authenticationEntryPoint(handler);
                e.accessDeniedHandler(handler);
            })
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .build();
    }
}
