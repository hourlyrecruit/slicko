package com.slicko.common.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Maps JWT claims to authorities (PDF s22): roles[] -> ROLE_x, permissions[] -> as-is (e.g. product:write).
 * Use with @PreAuthorize("hasAuthority('product:write')"). userId = jwt.getSubject() (NEVER from request body).
 */
public class SlickoJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> auths = new ArrayList<>();
        addAll(auths, jwt.getClaimAsStringList("roles"), "ROLE_");
        addAll(auths, jwt.getClaimAsStringList("permissions"), "");
        return new JwtAuthenticationToken(jwt, auths, jwt.getSubject());
    }
    private static void addAll(Collection<GrantedAuthority> out, List<String> values, String prefix) {
        if (values == null) return;
        values.forEach(v -> out.add(new SimpleGrantedAuthority(prefix + v)));
    }
}
