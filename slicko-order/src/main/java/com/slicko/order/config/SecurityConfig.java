package com.slicko.order.config;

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
                    "/actuator/health",
                    "/actuator/info",
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html"
                ).permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/checkout").hasRole("CUSTOMER")
                .requestMatchers("/api/v1/orders/**").hasRole("CUSTOMER")
                .requestMatchers("/api/v1/seller-orders/**").hasRole("SELLER")
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/**").hasAuthority("order.read.all")
                .requestMatchers(HttpMethod.POST, "/api/v1/admin/**").hasAuthority("order.cancel.any")
                .requestMatchers("/internal/v1/**").authenticated()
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
