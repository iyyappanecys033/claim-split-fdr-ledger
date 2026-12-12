package com.fdrledger.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fdrledger.domain.model.UserStatus;
import com.fdrledger.persistence.entity.*;
import com.fdrledger.persistence.repository.*;
import com.fdrledger.service.DomainException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Handles login, logout, TOTP MFA enrollment/verification/recovery, invitations, password reset, and disablement.
 */
@Service
public class AuthService {

    private static final Set<String> MFA_MANDATORY_ROLES = Set.of(
            "SUPER_ADMIN", "SECURITY_ADMIN", "INSTITUTION_ADMIN", "REGULATOR_APPROVER"
    );

    private final UserRepository userRepo;
    private final RoleRepository roleRepo;
    private final UserRoleRepository userRoleRepo;
    private final InstitutionRepository institutionRepo;
    private final UserInstitutionRepository userInstitutionRepo;
    private final MfaCredentialRepository mfaRepo;
    private final InvitationTokenRepository invitationRepo;
    private final PasswordResetTokenRepository resetRepo;
    private final PasswordPolicyService passwordService;
    private final LoginThrottleService throttleService;
    private final TokenHashService tokenHashService;
    private final AesGcmCryptoService cryptoService;
    private final TotpService totpService;
    private final SessionRevocationService sessionRevocationService;
    private final SecurityAuditService auditService;
    private final TenantAccessService tenantAccessService;
    private final ObjectMapper objectMapper;

    public AuthService(
            UserRepository userRepo,
            RoleRepository roleRepo,
            UserRoleRepository userRoleRepo,
            InstitutionRepository institutionRepo,
            UserInstitutionRepository userInstitutionRepo,
            MfaCredentialRepository mfaRepo,
            InvitationTokenRepository invitationRepo,
            PasswordResetTokenRepository resetRepo,
            PasswordPolicyService passwordService,
            LoginThrottleService throttleService,
            TokenHashService tokenHashService,
            AesGcmCryptoService cryptoService,
            TotpService totpService,
            SessionRevocationService sessionRevocationService,
            SecurityAuditService auditService,
            TenantAccessService tenantAccessService,
            ObjectMapper objectMapper
    ) {
        this.userRepo = userRepo;
        this.roleRepo = roleRepo;
        this.userRoleRepo = userRoleRepo;
        this.institutionRepo = institutionRepo;
        this.userInstitutionRepo = userInstitutionRepo;
        this.mfaRepo = mfaRepo;
        this.invitationRepo = invitationRepo;
        this.resetRepo = resetRepo;
        this.passwordService = passwordService;
        this.throttleService = throttleService;
        this.tokenHashService = tokenHashService;
        this.cryptoService = cryptoService;
        this.totpService = totpService;
        this.sessionRevocationService = sessionRevocationService;
        this.auditService = auditService;
        this.tenantAccessService = tenantAccessService;
        this.objectMapper = objectMapper;
    }

    public record LoginOutcome(Long userId, String email, UserStatus status, List<String> roles, boolean preMfaSetupOnly) {}
    public record MfaEnrollOutcome(String base32Secret, String provisioningUri, List<String> recoveryCodes) {}

    public LoginOutcome login(
            String email,
            String password,
            String mfaCode,
            String recoveryCode,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        String ip = request.getRemoteAddr();
        if (throttleService.isIpRateLimited(ip)) {
            auditService.recordAuthEvent(null, email, "LOGIN_RATE_LIMITED", ip);
            throw new DomainException(HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests", "Rate limit exceeded; retry later");
        }

        String normalizedEmail = email != null ? email.strip().toLowerCase() : "";
        UserEntity user = userRepo.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        if (user == null) {
            auditService.recordAuthEvent(null, normalizedEmail, "LOGIN_UNKNOWN_USER", ip);
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Authentication Failed", "Invalid credentials");
        }

        if (user.getStatus() == UserStatus.DISABLED || user.getStatus() == UserStatus.PENDING_ACTIVATION) {
            auditService.recordAuthEvent(user.getId(), normalizedEmail, "LOGIN_BLOCKED_STATUS", ip);
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Authentication Failed", "Invalid credentials");
        }

        if (throttleService.isAccountLocked(user, Instant.now())) {
            auditService.recordAuthEvent(user.getId(), normalizedEmail, "LOGIN_LOCKED_OUT", ip);
            throw new DomainException(HttpStatus.TOO_MANY_REQUESTS, "Account Locked", "Account temporarily locked; retry later");
        }

        if (!passwordService.matches(password, user.getPasswordHash())) {
            throttleService.recordFailure(user, ip);
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Authentication Failed", "Invalid credentials");
        }

        throttleService.resetFailures(user);
        List<String> roles = userRoleRepo.findActiveRoleNamesByUserId(user.getId());
        boolean mfaMandatory = roles.stream().anyMatch(MFA_MANDATORY_ROLES::contains);

        if (user.getStatus() == UserStatus.PASSWORD_SET_MFA_PENDING || (mfaMandatory && !user.isMfaEnabled())) {
            establishSession(user, roles, true, request, response);
            auditService.recordAuthEvent(user.getId(), normalizedEmail, "LOGIN_PRE_MFA_SETUP", ip);
            return new LoginOutcome(user.getId(), normalizedEmail, user.getStatus(), roles, true);
        }

        if (user.isMfaEnabled()) {
            verifySecondFactor(user, mfaCode, recoveryCode, ip);
        }

        establishSession(user, roles, false, request, response);
        auditService.recordAuthEvent(user.getId(), normalizedEmail, "LOGIN_SUCCESS", ip);
        return new LoginOutcome(user.getId(), normalizedEmail, user.getStatus(), roles, false);
    }

    private void verifySecondFactor(UserEntity user, String mfaCode, String recoveryCode, String ip) {
        MfaCredentialEntity cred = mfaRepo.findByUserId(user.getId())
                .orElseThrow(() -> new DomainException(HttpStatus.UNAUTHORIZED, "MFA Required", "MFA credentials missing"));

        if (mfaCode != null && !mfaCode.isBlank()) {
            String secret = cryptoService.decrypt(cred.getSecretCiphertext());
            if (!totpService.verifyCode(user.getId(), secret, mfaCode, Instant.now())) {
                auditService.recordAuthEvent(user.getId(), user.getEmail(), "MFA_VERIFICATION_FAILED", ip);
                throw new DomainException(HttpStatus.UNAUTHORIZED, "MFA Failed", "Invalid or replayed TOTP code");
            }
            return;
        }

        if (recoveryCode != null && !recoveryCode.isBlank()) {
            consumeRecoveryCode(user, cred, recoveryCode, ip);
            return;
        }

        auditService.recordAuthEvent(user.getId(), user.getEmail(), "MFA_CHALLENGE_REQUIRED", ip);
        throw new DomainException(HttpStatus.UNAUTHORIZED, "MFA Required", "TOTP or recovery code is required");
    }

    @Transactional
    protected void consumeRecoveryCode(UserEntity user, MfaCredentialEntity cred, String rawCode, String ip) {
        String candidateHash = totpService.hashRecoveryCode(rawCode);
        List<String> hashes = parseRecoveryHashes(cred.getRecoveryHashesJson());
        if (!hashes.remove(candidateHash)) {
            auditService.recordAuthEvent(user.getId(), user.getEmail(), "MFA_RECOVERY_FAILED", ip);
            throw new DomainException(HttpStatus.UNAUTHORIZED, "MFA Failed", "Invalid recovery code");
        }
        cred.setRecoveryHashesJson(writeRecoveryHashes(hashes));
        mfaRepo.save(cred);
        auditService.recordSecurityEvent(
                user.getId(), "MFA_RECOVERY_CODE_USED", "WARN", "USER", String.valueOf(user.getId()),
                Map.of("remainingCodes", hashes.size())
        );
    }

    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object principal = SecurityContextHolder.getContext().getAuthentication() != null
                ? SecurityContextHolder.getContext().getAuthentication().getPrincipal()
                : null;
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        if (principal instanceof AuthenticatedPrincipal ap) {
            auditService.recordAuthEvent(ap.userId(), ap.email(), "LOGOUT", request.getRemoteAddr());
        }
    }

    @Transactional
    public MfaEnrollOutcome enrollMfa(Long userId) {
        UserEntity user = userRepo.findById(userId)
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "User Not Found", "User missing"));

        String secret = totpService.generateBase32Secret();
        List<String> rawRecoveryCodes = totpService.generateRecoveryCodes(8);
        List<String> hashedRecoveryCodes = rawRecoveryCodes.stream().map(totpService::hashRecoveryCode).toList();

        MfaCredentialEntity cred = mfaRepo.findByUserId(userId).orElseGet(MfaCredentialEntity::new);
        cred.setUserId(userId);
        cred.setSecretCiphertext(cryptoService.encrypt(secret));
        cred.setRecoveryHashesJson(writeRecoveryHashes(hashedRecoveryCodes));
        cred.setVerifiedAt(null);
        mfaRepo.save(cred);

        auditService.recordSecurityEvent(
                userId, "MFA_ENROLLMENT_INITIATED", "INFO", "USER", String.valueOf(userId), Map.of()
        );
        return new MfaEnrollOutcome(secret, totpService.buildProvisioningUri(user.getEmail(), secret), rawRecoveryCodes);
    }

    @Transactional
    public LoginOutcome verifyMfaEnrollment(
            Long userId,
            String totpCode,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        UserEntity user = userRepo.findById(userId)
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "User Not Found", "User missing"));
        MfaCredentialEntity cred = mfaRepo.findByUserId(userId)
                .orElseThrow(() -> new DomainException(HttpStatus.BAD_REQUEST, "MFA Not Enrolled", "Enroll MFA first"));

        String secret = cryptoService.decrypt(cred.getSecretCiphertext());
        if (!totpService.verifyCode(userId, secret, totpCode, Instant.now())) {
            auditService.recordAuthEvent(userId, user.getEmail(), "MFA_VERIFICATION_FAILED", request.getRemoteAddr());
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Invalid TOTP", "TOTP verification failed");
        }

        cred.setVerifiedAt(Instant.now());
        mfaRepo.save(cred);

        user.setMfaEnabled(true);
        if (user.getStatus() == UserStatus.PASSWORD_SET_MFA_PENDING) {
            user.setStatus(UserStatus.ACTIVE);
        }
        userRepo.save(user);

        List<String> roles = userRoleRepo.findActiveRoleNamesByUserId(userId);
        establishSession(user, roles, false, request, response);

        auditService.recordSecurityEvent(
                userId, "MFA_ENROLLED", "INFO", "USER", String.valueOf(userId),
                Map.of("status", user.getStatus().name())
        );
        return new LoginOutcome(user.getId(), user.getEmail(), user.getStatus(), roles, false);
    }

    @PreAuthorize("@authz.hasPermission('USER_CREATE') and @authz.hasPermission('ROLE_ASSIGN')")
    @Transactional
    public String createInvitation(
            Long inviterUserId,
            String email,
            Long institutionId,
            String roleName,
            HttpSession session
    ) {
        RoleEntity role = roleRepo.findByName(roleName.strip().toUpperCase())
                .orElseThrow(() -> new DomainException(HttpStatus.BAD_REQUEST, "Invalid Role", "Unknown role: " + roleName));
        if ("SUPER_ADMIN".equals(role.getName())) {
            auditService.recordSecurityEventInNewTx(
                    inviterUserId, "UNAUTHORIZED_INVITATION_ATTEMPT", "WARN", "ROLE", role.getName(), Map.of()
            );
            throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Cannot invite SUPER_ADMIN via standard invitation");
        }

        if (inviterUserId != null) {
            List<String> inviterRoles = userRoleRepo.findActiveRoleNamesByUserId(inviterUserId);
            boolean isSuperAdmin = inviterRoles.contains("SUPER_ADMIN");
            boolean isInstAdmin = inviterRoles.contains("INSTITUTION_ADMIN");
            if (!isSuperAdmin && isInstAdmin) {
                if (!"INSTITUTION_USER".equals(role.getName())) {
                    auditService.recordSecurityEventInNewTx(
                            inviterUserId, "UNAUTHORIZED_ROLE_ASSIGNMENT_ATTEMPT", "WARN", "ROLE", role.getName(),
                            Map.of("reason", "INSTITUTION_ADMIN_SCOPE_EXCEEDED")
                    );
                    throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "INSTITUTION_ADMIN may only invite INSTITUTION_USER");
                }
                List<Long> allowedInstIds = tenantAccessService.getActiveInstitutionIds(inviterUserId);
                if (institutionId == null || !allowedInstIds.contains(institutionId)) {
                    auditService.recordSecurityEventInNewTx(
                            inviterUserId, "CROSS_TENANT_ACCESS_ATTEMPT", "WARN", "INSTITUTION",
                            String.valueOf(institutionId), Map.of("action", "CREATE_INVITATION")
                    );
                    throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Cannot invite user to another institution");
                }
            } else if (!isSuperAdmin) {
                auditService.recordSecurityEventInNewTx(
                        inviterUserId, "UNAUTHORIZED_INVITATION_ATTEMPT", "WARN", "ROLE", role.getName(), Map.of()
                );
                throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Not authorized to create invitations");
            }
        }

        if (institutionId != null && !institutionRepo.existsById(institutionId)) {
            throw new DomainException(HttpStatus.NOT_FOUND, "Institution Not Found", "No institution id=" + institutionId);
        }

        String rawToken = tokenHashService.generateRandomToken();
        InvitationTokenEntity inv = new InvitationTokenEntity();
        inv.setEmail(email.strip().toLowerCase());
        inv.setInstitutionId(institutionId);
        inv.setRoleName(role.getName());
        inv.setTokenHash(tokenHashService.hashToken(rawToken));
        inv.setExpiresAt(Instant.now().plus(48, ChronoUnit.HOURS));
        inv.setInvitedBy(inviterUserId);
        invitationRepo.save(inv);

        auditService.recordSecurityEvent(
                inviterUserId, "INVITATION_CREATED", "INFO", "INVITATION", String.valueOf(inv.getId()),
                Map.of("roleName", role.getName())
        );
        return rawToken;
    }

    @Transactional
    public UserEntity acceptInvitation(String rawToken, String fullName, String password) {
        String tokenHash = tokenHashService.hashToken(rawToken);
        InvitationTokenEntity inv = invitationRepo.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new DomainException(HttpStatus.BAD_REQUEST, "Invalid Invitation", "Invitation token invalid"));

        Instant now = Instant.now();
        if (inv.getUsedAt() != null || inv.getRevokedAt() != null || !inv.getExpiresAt().isAfter(now)) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invitation Unavailable", "Invitation expired, used, or revoked");
        }
        if (userRepo.existsByEmailIgnoreCase(inv.getEmail())) {
            throw new DomainException(HttpStatus.CONFLICT, "Account Exists", "An account with this email already exists");
        }

        RoleEntity role = roleRepo.findByName(inv.getRoleName())
                .orElseThrow(() -> new IllegalStateException("Invited role missing: " + inv.getRoleName()));

        boolean mfaMandatory = MFA_MANDATORY_ROLES.contains(role.getName());
        UserEntity user = new UserEntity();
        user.setEmail(inv.getEmail());
        user.setFullName(fullName.strip());
        user.setPasswordHash(passwordService.encodeAndValidate(password));
        user.setStatus(mfaMandatory ? UserStatus.PASSWORD_SET_MFA_PENDING : UserStatus.ACTIVE);
        user.setMfaEnabled(false);
        user = userRepo.save(user);

        UserRoleEntity ur = new UserRoleEntity();
        ur.setUserId(user.getId());
        ur.setRoleId(role.getId());
        ur.setAssignedBy(inv.getInvitedBy());
        userRoleRepo.save(ur);

        if (inv.getInstitutionId() != null) {
            UserInstitutionEntity ui = new UserInstitutionEntity();
            ui.setUserId(user.getId());
            ui.setInstitutionId(inv.getInstitutionId());
            ui.setStatus("ACTIVE");
            ui.setPrimary(true);
            ui.setAssignedBy(inv.getInvitedBy());
            userInstitutionRepo.save(ui);
        }

        inv.setUsedAt(now);
        invitationRepo.save(inv);

        auditService.recordSecurityEvent(
                user.getId(), "INVITATION_ACCEPTED", "INFO", "USER", String.valueOf(user.getId()),
                Map.of("roleName", role.getName())
        );
        return user;
    }

    @Transactional
    public Optional<String> requestPasswordReset(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        UserEntity user = userRepo.findByEmailIgnoreCase(email.strip()).orElse(null);
        if (user == null || user.getStatus() == UserStatus.DISABLED) {
            return Optional.empty();
        }

        String rawToken = tokenHashService.generateRandomToken();
        PasswordResetTokenEntity reset = new PasswordResetTokenEntity();
        reset.setUserId(user.getId());
        reset.setTokenHash(tokenHashService.hashToken(rawToken));
        reset.setExpiresAt(Instant.now().plus(15, ChronoUnit.MINUTES));
        resetRepo.save(reset);

        auditService.recordSecurityEvent(
                user.getId(), "PASSWORD_RESET_REQUESTED", "INFO", "USER", String.valueOf(user.getId()), Map.of()
        );
        return Optional.of(rawToken);
    }

    @Transactional
    public void confirmPasswordReset(String rawToken, String newPassword) {
        String tokenHash = tokenHashService.hashToken(rawToken);
        PasswordResetTokenEntity reset = resetRepo.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new DomainException(HttpStatus.BAD_REQUEST, "Invalid Token", "Password reset token invalid"));

        Instant now = Instant.now();
        if (reset.getUsedAt() != null || reset.getRevokedAt() != null || !reset.getExpiresAt().isAfter(now)) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Token Unavailable", "Password reset token expired, used, or revoked");
        }

        UserEntity user = userRepo.findById(reset.getUserId())
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "User Not Found", "User missing"));

        user.setPasswordHash(passwordService.encodeAndValidate(newPassword));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepo.save(user);

        reset.setUsedAt(now);
        resetRepo.save(reset);

        int revoked = sessionRevocationService.revokeAllForUser(user.getId());
        auditService.recordSecurityEvent(
                user.getId(), "PASSWORD_RESET_COMPLETED", "INFO", "USER", String.valueOf(user.getId()),
                Map.of("sessionsRevoked", revoked)
        );
    }

    @PreAuthorize("@authz.hasPermission('USER_DISABLE')")
    @Transactional
    public void disableUser(Long actorUserId, Long targetUserId) {
        if (Objects.equals(actorUserId, targetUserId)) {
            throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Cannot disable your own account");
        }
        UserEntity target = userRepo.findById(targetUserId)
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "User Not Found", "User missing"));

        List<String> actorRoles = userRoleRepo.findActiveRoleNamesByUserId(actorUserId);
        List<String> targetRoles = userRoleRepo.findActiveRoleNamesByUserId(targetUserId);
        boolean isSuperAdmin = actorRoles.contains("SUPER_ADMIN");
        boolean isSecAdmin = actorRoles.contains("SECURITY_ADMIN");

        if (!isSuperAdmin) {
            if (targetRoles.contains("SUPER_ADMIN")) {
                auditService.recordSecurityEventInNewTx(
                        actorUserId, "UNAUTHORIZED_DISABLE_ATTEMPT", "WARN", "USER", String.valueOf(targetUserId),
                        Map.of("reason", "CANNOT_DISABLE_SUPER_ADMIN")
                );
                throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Cannot disable SUPER_ADMIN");
            }
            if (!isSecAdmin && actorRoles.contains("INSTITUTION_ADMIN")) {
                boolean targetHasOnlyInstUser = targetRoles.stream().allMatch("INSTITUTION_USER"::equals);
                if (!targetHasOnlyInstUser) {
                    auditService.recordSecurityEventInNewTx(
                            actorUserId, "UNAUTHORIZED_DISABLE_ATTEMPT", "WARN", "USER", String.valueOf(targetUserId),
                            Map.of("reason", "PRIVILEGED_TARGET")
                    );
                    throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "INSTITUTION_ADMIN may only disable INSTITUTION_USER");
                }
                List<Long> actorInsts = tenantAccessService.getActiveInstitutionIds(actorUserId);
                List<Long> targetInsts = tenantAccessService.getActiveInstitutionIds(targetUserId);
                boolean sharesInst = targetInsts.stream().anyMatch(actorInsts::contains);
                if (!sharesInst) {
                    auditService.recordSecurityEventInNewTx(
                            actorUserId, "CROSS_TENANT_ACCESS_ATTEMPT", "WARN", "USER", String.valueOf(targetUserId),
                            Map.of("action", "DISABLE_USER")
                    );
                    throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Cannot disable user from another institution");
                }
            }
        }

        target.setStatus(UserStatus.DISABLED);
        userRepo.save(target);

        int revoked = sessionRevocationService.revokeAllForUser(targetUserId);
        auditService.recordSecurityEvent(
                actorUserId, "ACCOUNT_DISABLED", "WARN", "USER", String.valueOf(targetUserId),
                Map.of("sessionsRevoked", revoked)
        );
    }

    private void establishSession(
            UserEntity user,
            List<String> roles,
            boolean preMfaOnly,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                user.getId(), user.getEmail(), user.getStatus(), roles, preMfaOnly
        );
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        if (preMfaOnly) {
            authorities.add(new SimpleGrantedAuthority("ROLE_PRE_MFA_SETUP"));
        } else {
            authorities.add(new SimpleGrantedAuthority("ROLE_ACTIVE_USER"));
            for (String role : roles) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(principal, null, authorities);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);

        request.getSession(true);
        request.changeSessionId();
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
    }

    private List<String> parseRecoveryHashes(String json) {
        try {
            return new ArrayList<>(objectMapper.readValue(json, new TypeReference<List<String>>() {}));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse recovery hashes", e);
        }
    }

    private String writeRecoveryHashes(List<String> hashes) {
        try {
            return objectMapper.writeValueAsString(hashes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize recovery hashes", e);
        }
    }
}
