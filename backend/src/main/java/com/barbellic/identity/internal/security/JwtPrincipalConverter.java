package com.barbellic.identity.internal.security;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.Role;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class JwtPrincipalConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        String email = jwt.getClaimAsString("email");
        String roleStr = jwt.getClaimAsString("role");
        Role role = (roleStr != null) ? Role.valueOf(roleStr) : Role.ROLE_USER;
        var user = new AuthenticatedUser(userId, email, role);
        return new UsernamePasswordAuthenticationToken(user, jwt, user.authorities());
    }
}
