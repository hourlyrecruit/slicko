package com.slicko.shipping.service;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/** Caller identity taken from the validated JWT (sub = user id; never from a request body). */
public record Actor(UUID userId, Set<String> authorities) {
    public static Actor from(Authentication auth) {
        return new Actor(UUID.fromString(auth.getName()),
                auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet()));
    }

    public boolean hasRole(String role) { return authorities.contains("ROLE_" + role); }

    /** Platform operator: ADMIN / SUPER_ADMIN role or the operations permission. */
    public boolean platform() {
        return hasRole("ADMIN") || hasRole("SUPER_ADMIN") || authorities.contains("order.cancel.any");
    }

    /** Customer-support style read access to tracking. */
    public boolean platformOrSupport() { return platform() || hasRole("SUPPORT") || authorities.contains("order.read.all"); }

    /** Role label stored in delivery_status_history.actor_role (max 20). */
    public String roleLabel() {
        if (hasRole("SUPER_ADMIN")) return "SUPER_ADMIN";
        if (hasRole("ADMIN")) return "ADMIN";
        if (hasRole("SELLER")) return "SELLER";
        if (hasRole("SUPPORT")) return "SUPPORT";
        if (hasRole("CUSTOMER")) return "CUSTOMER";
        return platform() ? "ADMIN" : "UNKNOWN";
    }
}
