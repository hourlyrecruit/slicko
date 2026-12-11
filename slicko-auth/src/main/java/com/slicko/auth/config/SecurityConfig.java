package com.slicko.auth.config;

import com.slicko.common.security.InternalServiceAuthenticationFilter;
import com.slicko.common.security.SlickoJwtConverter;
import com.slicko.common.security.SlickoSecurityExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Every service re-validates the JWT (PDF s22.2: Gateway-only is NOT enough).
 * Use @PreAuthorize("hasAuthority('perm')") on methods + ownership checks (resource.userId == jwt.sub) in the service layer.
 * Public endpoints for this service are listed explicitly below; everything else requires authentication.
 * Swagger/OpenAPI must be disabled or protected in production.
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
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/register").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/refresh").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/password/forgot").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/password/reset").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/verify/email").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/verify/email/resend").authenticated()
                .requestMatchers(HttpMethod.GET, "/.well-known/jwks.json").permitAll()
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
