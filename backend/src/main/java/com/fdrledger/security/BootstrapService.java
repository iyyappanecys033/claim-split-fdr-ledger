package com.fdrledger.security;

import com.fdrledger.config.AppProperties;
import com.fdrledger.domain.model.UserStatus;
import com.fdrledger.persistence.entity.*;
import com.fdrledger.persistence.repository.*;
import com.fdrledger.service.DomainException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * Atomic, concurrency-safe one-time SUPER_ADMIN bootstrap service.
 */
@Service
public class BootstrapService {

    private static final int BOOTSTRAP_ROW_ID = 1;
    private static final long TOKEN_TTL_HOURS = 1;

    private final BootstrapStateRepository bootstrapStateRepo;
    private final UserRepository userRepo;
    private final RoleRepository roleRepo;
    private final UserRoleRepository userRoleRepo;
    private final InvitationTokenRepository invitationRepo;
    private final TokenHashService tokenHashService;
    private final PasswordPolicyService passwordPolicyService;
    private final SecurityAuditService auditService;
    private final AppProperties properties;

    public BootstrapService(
            BootstrapStateRepository bootstrapStateRepo,
            UserRepository userRepo,
            RoleRepository roleRepo,
            UserRoleRepository userRoleRepo,
            InvitationTokenRepository invitationRepo,
            TokenHashService tokenHashService,
            PasswordPolicyService passwordPolicyService,
            SecurityAuditService auditService,
            AppProperties properties
    ) {
        this.bootstrapStateRepo = bootstrapStateRepo;
        this.userRepo = userRepo;
        this.roleRepo = roleRepo;
        this.userRoleRepo = userRoleRepo;
        this.invitationRepo = invitationRepo;
        this.tokenHashService = tokenHashService;
        this.passwordPolicyService = passwordPolicyService;
        this.auditService = auditService;
        this.properties = properties;
    }

    public record BootstrapResult(Long userId, String email, String oneTimeActivationToken, Instant expiresAt) {}

    @Transactional
    public BootstrapResult initializeSuperAdmin(String email, String fullName) {
        if (properties.auth() == null || !properties.auth().bootstrapEnabled()) {
            throw new DomainException(HttpStatus.FORBIDDEN, "Bootstrap Disabled", "BOOTSTRAP_ENABLED is false");
        }

        BootstrapStateEntity state = bootstrapStateRepo.findByIdForUpdate(BOOTSTRAP_ROW_ID)
                .orElseThrow(() -> new IllegalStateException("bootstrap_state row id=1 missing"));

        if (state.isCompleted() || userRepo.count() > 0) {
            throw new DomainException(
                    HttpStatus.CONFLICT,
                    "Bootstrap Already Completed",
                    "Initial administrator has already been provisioned"
            );
        }

        String normalizedEmail = email.strip().toLowerCase();
        UserEntity admin = new UserEntity();
        admin.setEmail(normalizedEmail);
        admin.setFullName(fullName.strip());
        admin.setPasswordHash("!PENDING_ACTIVATION!");
        admin.setStatus(UserStatus.PENDING_ACTIVATION);
        admin.setMfaEnabled(false);
        admin = userRepo.save(admin);

        RoleEntity superAdminRole = roleRepo.findByName("SUPER_ADMIN")
                .orElseThrow(() -> new IllegalStateException("SUPER_ADMIN role not seeded"));
        UserRoleEntity ur = new UserRoleEntity();
        ur.setUserId(admin.getId());
        ur.setRoleId(superAdminRole.getId());
        userRoleRepo.save(ur);

        String rawToken = tokenHashService.generateRandomToken();
        Instant expiresAt = Instant.now().plus(TOKEN_TTL_HOURS, ChronoUnit.HOURS);

        InvitationTokenEntity inv = new InvitationTokenEntity();
        inv.setEmail(normalizedEmail);
        inv.setRoleName("SUPER_ADMIN");
        inv.setTokenHash(tokenHashService.hashToken(rawToken));
        inv.setExpiresAt(expiresAt);
        invitationRepo.save(inv);

        state.setCompleted(true);
        state.setCompletedAt(Instant.now());
        bootstrapStateRepo.save(state);

        auditService.recordSecurityEvent(
                admin.getId(),
                "BOOTSTRAP_SUPER_ADMIN_PROVISIONED",
                "INFO",
                "USER",
                String.valueOf(admin.getId()),
                Map.of("status", UserStatus.PENDING_ACTIVATION.name())
        );

        return new BootstrapResult(admin.getId(), normalizedEmail, rawToken, expiresAt);
    }

    @Transactional
    public UserEntity completePasswordSetup(String rawToken, String newPassword) {
        String tokenHash = tokenHashService.hashToken(rawToken);
        InvitationTokenEntity inv = invitationRepo.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new DomainException(HttpStatus.BAD_REQUEST, "Invalid Token", "Activation token is invalid"));

        Instant now = Instant.now();
        if (inv.getUsedAt() != null || inv.getRevokedAt() != null || !inv.getExpiresAt().isAfter(now)) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Token Unavailable", "Activation token is expired, used, or revoked");
        }
        if (!"SUPER_ADMIN".equals(inv.getRoleName())) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Token", "Not a bootstrap activation token");
        }

        UserEntity admin = userRepo.findByEmailIgnoreCase(inv.getEmail())
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "User Not Found", "Bootstrap user missing"));

        if (admin.getStatus() != UserStatus.PENDING_ACTIVATION) {
            throw new DomainException(HttpStatus.CONFLICT, "Already Activated", "Password setup already completed");
        }

        admin.setPasswordHash(passwordPolicyService.encodeAndValidate(newPassword));
        admin.setStatus(UserStatus.PASSWORD_SET_MFA_PENDING);
        userRepo.save(admin);

        inv.setUsedAt(now);
        invitationRepo.save(inv);

        auditService.recordSecurityEvent(
                admin.getId(),
                "BOOTSTRAP_PASSWORD_SET",
                "INFO",
                "USER",
                String.valueOf(admin.getId()),
                Map.of("nextStatus", UserStatus.PASSWORD_SET_MFA_PENDING.name())
        );
        return admin;
    }
}
