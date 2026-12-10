package com.slicko.commission.config;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.ArrayList;
import java.util.List;

/**
 * roles become ROLE_x authorities. Permissions are read from "perms" (what slicko-auth issues) and from
 * "permissions" (what the shared SlickoJwtConverter expects).
 */
public class SlickoPermissionConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        add(authorities, jwt.getClaimAsStringList("roles"), "ROLE_");
        add(authorities, jwt.getClaimAsStringList("perms"), "");
        add(authorities, jwt.getClaimAsStringList("permissions"), "");
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }

    private static void add(List<GrantedAuthority> out, List<String> values, String prefix) {
        if (values != null) values.forEach(v -> out.add(new SimpleGrantedAuthority(prefix + v)));
    }
}
