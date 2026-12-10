
package com.slicko.catalog.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;

/**
 * JWT configuration for SLICKO Catalog Service.
 *
 * Validates JWT tokens issued by the SLICKO Auth Service.
 * The issuer URI must match the issuer configured in Auth Service.
 */
@Configuration
public class JwtConfig {

    @Value("${slicko.security.jwt.issuer-uri}")
    private String issuerUri;

    /**
     * Creates a JWT decoder using the configured issuer.
     *
     * Spring Security validates the token signature and issuer.
     */
    @Bean
    public JwtDecoder jwtDecoder() {
        return JwtDecoders.fromIssuerLocation(issuerUri);
    }
}
