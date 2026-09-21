package com.relic.identity.infrastructure;

import com.relic.identity.IdentityContext;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.UUID;

/** Adapter duy nhất dịch Spring Security principal thành contract trung lập của Identity. */
@Component
public class SpringSecurityIdentityContext implements IdentityContext {

    @Override
    public Actor requireCurrentActor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)
                || !authentication.isAuthenticated()) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated RELIC account required");
        }

        var jwt = jwtAuthentication.getToken();
        var roles = EnumSet.noneOf(Role.class);
        var roleClaims = jwt.getClaimAsStringList("roles");
        if (roleClaims != null) {
            for (var value : roleClaims) {
                try {
                    roles.add(Role.valueOf(value));
                } catch (IllegalArgumentException ignoredUnknownRole) {
                    // Token có role lạ không được tự động cấp quyền mới cho domain.
                }
            }
        }

        return new Actor(
                UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString("email"),
                roles
        );
    }
}
