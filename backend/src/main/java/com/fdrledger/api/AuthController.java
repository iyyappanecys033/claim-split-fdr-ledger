package com.fdrledger.api;

import com.fdrledger.security.AuthService;
import com.fdrledger.security.AuthService.LoginOutcome;
import com.fdrledger.security.AuthService.MfaEnrollOutcome;
import com.fdrledger.security.AuthenticatedPrincipal;
import com.fdrledger.security.BootstrapService;
import com.fdrledger.security.BootstrapService.BootstrapResult;
import com.fdrledger.security.TenantAccessService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final BootstrapService bootstrapService;
    private final TenantAccessService tenantAccessService;

    public AuthController(
            AuthService authService,
            BootstrapService bootstrapService,
            TenantAccessService tenantAccessService
    ) {
        this.authService = authService;
        this.bootstrapService = bootstrapService;
        this.tenantAccessService = tenantAccessService;
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password, String mfaCode, String recoveryCode) {}
    public record BootstrapInitRequest(@NotBlank @Email String email, @NotBlank String fullName) {}
    public record BootstrapActivateRequest(@NotBlank String token, @NotBlank String password) {}
    public record MfaVerifyRequest(@NotBlank String totpCode) {}
    public record ActiveInstitutionRequest(@NotNull Long institutionId) {}
    public record InviteCreateRequest(@NotBlank @Email String email, Long institutionId, @NotBlank String roleName) {}
    public record InviteAcceptRequest(@NotBlank String token, @NotBlank String fullName, @NotBlank String password) {}
    public record PasswordResetRequest(@NotBlank @Email String email) {}
    public record PasswordResetConfirmRequest(@NotBlank String token, @NotBlank String newPassword) {}

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @PostMapping("/login")
    public LoginOutcome login(
            @Valid @RequestBody LoginRequest req,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        return authService.login(req.email(), req.password(), req.mfaCode(), req.recoveryCode(), request, response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public AuthenticatedPrincipal me(Authentication authentication) {
        return (AuthenticatedPrincipal) authentication.getPrincipal();
    }

    @PostMapping("/active-institution")
    public Map<String, Long> selectActiveInstitution(
            @Valid @RequestBody ActiveInstitutionRequest req,
            Authentication authentication,
            HttpSession session
    ) {
        AuthenticatedPrincipal principal = (AuthenticatedPrincipal) authentication.getPrincipal();
        Long activeId = tenantAccessService.selectActiveInstitution(principal.userId(), req.institutionId(), session);
        return Map.of("activeInstitutionId", activeId);
    }

    @PostMapping("/bootstrap/init")
    public ResponseEntity<BootstrapResult> bootstrapInit(@Valid @RequestBody BootstrapInitRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(bootstrapService.initializeSuperAdmin(req.email(), req.fullName()));
    }

    @PostMapping("/bootstrap/activate")
    public Map<String, Object> bootstrapActivate(@Valid @RequestBody BootstrapActivateRequest req) {
        var admin = bootstrapService.completePasswordSetup(req.token(), req.password());
        return Map.of("userId", admin.getId(), "status", admin.getStatus().name());
    }

    @PostMapping("/mfa/enroll")
    public MfaEnrollOutcome enrollMfa(Authentication authentication) {
        AuthenticatedPrincipal principal = (AuthenticatedPrincipal) authentication.getPrincipal();
        return authService.enrollMfa(principal.userId());
    }

    @PostMapping("/mfa/verify")
    public LoginOutcome verifyMfa(
            @Valid @RequestBody MfaVerifyRequest req,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        AuthenticatedPrincipal principal = (AuthenticatedPrincipal) authentication.getPrincipal();
        return authService.verifyMfaEnrollment(principal.userId(), req.totpCode(), request, response);
    }

    @PostMapping("/invitations")
    public ResponseEntity<Map<String, String>> createInvitation(
            @Valid @RequestBody InviteCreateRequest req,
            Authentication authentication,
            HttpServletRequest request
    ) {
        AuthenticatedPrincipal principal = (AuthenticatedPrincipal) authentication.getPrincipal();
        String rawToken = authService.createInvitation(
                principal.userId(), req.email(), req.institutionId(), req.roleName(), request.getSession(false)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("invitationToken", rawToken));
    }

    @PostMapping("/invitations/accept")
    public ResponseEntity<Map<String, Object>> acceptInvitation(@Valid @RequestBody InviteAcceptRequest req) {
        var user = authService.acceptInvitation(req.token(), req.fullName(), req.password());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("userId", user.getId(), "status", user.getStatus().name()));
    }

    @PostMapping("/password-reset/request")
    public ResponseEntity<Map<String, String>> requestReset(@Valid @RequestBody PasswordResetRequest req) {
        authService.requestPasswordReset(req.email());
        return ResponseEntity.accepted().body(Map.of("message", "If the account exists, reset instructions have been issued"));
    }

    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> confirmReset(@Valid @RequestBody PasswordResetConfirmRequest req) {
        authService.confirmPasswordReset(req.token(), req.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{userId}/disable")
    public ResponseEntity<Void> disableUser(@PathVariable Long userId, Authentication authentication) {
        AuthenticatedPrincipal principal = (AuthenticatedPrincipal) authentication.getPrincipal();
        authService.disableUser(principal.userId(), userId);
        return ResponseEntity.noContent().build();
    }
}
