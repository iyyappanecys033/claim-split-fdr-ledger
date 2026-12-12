package com.fdrledger.security;

import com.fdrledger.domain.model.UserStatus;
import java.io.Serializable;
import java.security.Principal;
import java.util.List;

/**
 * Immutable authenticated principal stored in Spring Session.
 * getName() returns userId so Spring Session JDBC PRINCIPAL_NAME indexes by immutable users.id.
 */
public record AuthenticatedPrincipal(
        Long userId,
        String email,
        UserStatus status,
        List<String> roles,
        boolean preMfaSetupOnly
) implements Principal, Serializable {

    @Override
    public String getName() {
        return String.valueOf(userId);
    }
}
