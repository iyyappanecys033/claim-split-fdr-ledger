package com.fdrledger.security;

import com.fdrledger.config.AppProperties;
import com.fdrledger.domain.model.UserStatus;
import com.fdrledger.persistence.entity.UserEntity;
import com.fdrledger.persistence.repository.UserRepository;
import com.fdrledger.persistence.repository.UserRoleRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Live database-backed RBAC permission evaluator (@PreAuthorize("@authz.hasPermission(...)")).
 * Always re-evaluates user status and non-revoked role_permissions from DB to prevent stale privileges.
 */
@Service("authz")
public class AuthorizationService {

    private final UserRepository userRepo;
    private final UserRoleRepository userRoleRepo;
    private final SecurityAuditService auditService;
    private final AppProperties properties;

    public AuthorizationService(
            UserRepository userRepo,
            UserRoleRepository userRoleRepo,
            SecurityAuditService auditService,
            AppProperties properties
    ) {
        this.userRepo = userRepo;
        this.userRoleRepo = userRoleRepo;
        this.auditService = auditService;
        this.properties = properties;
    }

    public boolean hasPermission(String permissionCode) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            if (isDemoModeActive()) {
                return true;
            }
            return false;
        }
        if (principal.preMfaSetupOnly()) {
            auditService.recordSecurityEventInNewTx(
                    principal.userId(), "AUTHORIZATION_DENIED", "WARN", "PERMISSION", permissionCode,
                    Map.of("reason", "PRE_MFA_SETUP_BLOCKED")
            );
            return false;
        }

        UserEntity user = userRepo.findById(principal.userId()).orElse(null);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            auditService.recordSecurityEventInNewTx(
                    principal.userId(), "AUTHORIZATION_DENIED", "WARN", "PERMISSION", permissionCode,
                    Map.of("reason", "USER_NOT_ACTIVE")
            );
            return false;
        }

        List<String> perms = userRoleRepo.findActivePermissionCodesByUserId(principal.userId());
        boolean allowed = perms.contains(permissionCode);
        if (!allowed) {
            auditService.recordSecurityEventInNewTx(
                    principal.userId(), "AUTHORIZATION_DENIED", "WARN", "PERMISSION", permissionCode,
                    Map.of("reason", "MISSING_PERMISSION")
            );
        }
        return allowed;
    }

    public boolean hasAnyRole(Long userId, String... roleNames) {
        List<String> activeRoles = userRoleRepo.findActiveRoleNamesByUserId(userId);
        for (String r : roleNames) {
            if (activeRoles.contains(r)) {
                return true;
            }
        }
        return false;
    }

    public List<String> getActiveRoles(Long userId) {
        return userRoleRepo.findActiveRoleNamesByUserId(userId);
    }

    public boolean isDemoModeActive() {
        return properties.auth() != null && properties.auth().demoEnabled();
    }
}
