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
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("slicko-auth")
                .audience(List.of("slicko"))
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(ttlSeconds, ChronoUnit.SECONDS))
                .id(UUID.randomUUID().toString())
                .claim("roles", roles)
                .claim("permissions", permissions)
                .claim("token_type", "access")
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keyHolder.getRsaKey().getKeyID()).build();
        Jwt jwt = encoder.encode(JwtEncoderParameters.from(header, claims));
        return jwt.getTokenValue();
    }

    public RSAKey getRsaKey() { return keyHolder.getRsaKey(); }
    public JWKSet getJwkSet() { return new JWKSet(keyHolder.getRsaKey().toPublicJWK()); }
}