package com.slicko.seller.util;

import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** Who performed an action, taken from the validated token only. */
public record Actors(UUID authUserId, String role) {

    /** Role recorded in the audit trail: the strongest platform role on the token. */
    public static Actors from(Jwt jwt) {
        return new Actors(UUID.fromString(jwt.getSubject()), primaryRole(jwt.getClaimAsStringList("roles")));
    }

    private static String primaryRole(List<String> roles) {
        if (roles == null || roles.isEmpty()) return "UNKNOWN";
        for (String candidate : List.of("SUPER_ADMIN", "ADMIN", "SUPPORT", "SELLER", "CUSTOMER")) {
            if (roles.contains(candidate)) return candidate;
        }
        return roles.get(0);
    }
}
