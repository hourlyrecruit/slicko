package com.slicko.auth.security;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private final JwtEncoder encoder;
    private final JwtKeyHolder keyHolder;

    public JwtService(JwtEncoder encoder, JwtKeyHolder keyHolder) {
        this.encoder = encoder;
        this.keyHolder = keyHolder;
    }

    public String issueAccessToken(UUID userId, List<String> roles, List<String> permissions, long ttlSeconds) {
        return issueAccessToken(userId, roles, permissions, ttlSeconds, null);
    }

    /**
     * Issues an access token. When {@code email} is non-null it is added as the
     * {@code email} claim, which downstream services (order checkout) read for
     * the order receipt. Service tokens pass null and carry no email claim.
     */
    public String issueAccessToken(UUID userId, List<String> roles, List<String> permissions,
                                   long ttlSeconds, String email) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("slicko-auth")
                .audience(List.of("slicko"))
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(ttlSeconds, ChronoUnit.SECONDS))
                .id(UUID.randomUUID().toString())
                .claim("roles", roles)
                .claim("permissions", permissions)
                .claim("token_type", "access");
        if (email != null && !email.isBlank()) {
            claims.claim("email", email);
        }
        JwtClaimsSet claimsSet = claims.build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keyHolder.getRsaKey().getKeyID()).build();
        Jwt jwt = encoder.encode(JwtEncoderParameters.from(header, claimsSet));
        return jwt.getTokenValue();
    }

    public RSAKey getRsaKey() { return keyHolder.getRsaKey(); }
    public JWKSet getJwkSet() { return new JWKSet(keyHolder.getRsaKey().toPublicJWK()); }
}