package com.slicko.seller.config;

import com.slicko.common.security.InternalServiceAuthenticationFilter;
import com.slicko.common.security.SlickoJwtConverter;
import com.slicko.common.security.SlickoSecurityExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Every service re-validates the JWT; the gateway is not trusted on its own.
 * Seller onboarding endpoints require an authenticated customer; admin decisions require the
 * seller.approve permission (enforced with @PreAuthorize on the controller methods).
 * There are no public business endpoints on this service.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, InternalServiceAuthenticationFilter internalFilter) throws Exception {
        http.csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus",
                                 "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(new SlickoJwtConverter())))
            .addFilterAfter(internalFilter, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .exceptionHandling(e -> {
                SlickoSecurityExceptionHandler h = new SlickoSecurityExceptionHandler();
                e.authenticationEntryPoint(h).accessDeniedHandler(h);
            });
        return http.build();
    }
}
