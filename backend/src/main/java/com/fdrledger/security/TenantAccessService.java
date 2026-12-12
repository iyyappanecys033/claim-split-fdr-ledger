package com.fdrledger.security;

import com.fdrledger.persistence.entity.FdrInstrumentEntity;
import com.fdrledger.persistence.entity.InstitutionEntity;
import com.fdrledger.persistence.entity.UserInstitutionEntity;
import com.fdrledger.persistence.repository.FdrInstrumentRepository;
import com.fdrledger.persistence.repository.InstitutionRepository;
import com.fdrledger.persistence.repository.UserInstitutionRepository;
import com.fdrledger.persistence.repository.UserRoleRepository;
import com.fdrledger.service.DomainException;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Resolves and enforces server-side institution membership (ABAC) from user_institutions.
 * Never trusts client-supplied institution IDs as proof of access.
 */
@Service
public class TenantAccessService {

    public static final String ACTIVE_INSTITUTION_SESSION_ATTR = "FDR_ACTIVE_INSTITUTION_ID";
    private static final Set<String> GLOBAL_READ_ROLES = Set.of(
            "REGULATOR_REVIEWER", "REGULATOR_APPROVER", "AUDITOR"
    );

    private final UserInstitutionRepository userInstitutionRepo;
    private final UserRoleRepository userRoleRepo;
    private final InstitutionRepository institutionRepo;
    private final FdrInstrumentRepository instrumentRepo;
    private final SecurityAuditService auditService;

    public TenantAccessService(
            UserInstitutionRepository userInstitutionRepo,
            UserRoleRepository userRoleRepo,
            InstitutionRepository institutionRepo,
            FdrInstrumentRepository instrumentRepo,
            SecurityAuditService auditService
    ) {
        this.userInstitutionRepo = userInstitutionRepo;
        this.userRoleRepo = userRoleRepo;
        this.institutionRepo = institutionRepo;
        this.instrumentRepo = instrumentRepo;
        this.auditService = auditService;
    }

    public AuthenticatedPrincipal currentPrincipalOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedPrincipal ap) {
            return ap;
        }
        return null;
    }

    public Long selectActiveInstitution(Long userId, Long institutionId, HttpSession session) {
        boolean member = userInstitutionRepo.existsByUserIdAndInstitutionIdAndStatusAndRevokedAtIsNull(
                userId, institutionId, "ACTIVE"
        );
        if (!member) {
            auditService.recordSecurityEventInNewTx(
                    userId, "CROSS_TENANT_ACCESS_ATTEMPT", "WARN", "INSTITUTION", String.valueOf(institutionId),
                    Map.of("action", "SELECT_ACTIVE_INSTITUTION")
            );
            throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "No active membership for requested institution");
        }
        session.setAttribute(ACTIVE_INSTITUTION_SESSION_ATTR, institutionId);
        return institutionId;
    }

    public Optional<List<Long>> resolveScopedInstitutionIds(AuthenticatedPrincipal principal, HttpSession session) {
        List<String> roles = userRoleRepo.findActiveRoleNamesByUserId(principal.userId());
        if (roles.stream().anyMatch(GLOBAL_READ_ROLES::contains)) {
            return Optional.empty();
        }

        List<UserInstitutionEntity> memberships = userInstitutionRepo
                .findByUserIdAndStatusAndRevokedAtIsNull(principal.userId(), "ACTIVE");
        if (memberships.isEmpty()) {
            auditService.recordSecurityEventInNewTx(
                    principal.userId(), "AUTHORIZATION_DENIED", "WARN", "INSTITUTION", "NONE",
                    Map.of("reason", "NO_ACTIVE_MEMBERSHIP")
            );
            throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "No active institution membership");
        }

        Object attr = session != null ? session.getAttribute(ACTIVE_INSTITUTION_SESSION_ATTR) : null;
        if (attr instanceof Long selectedId) {
            boolean stillValid = memberships.stream().anyMatch(m -> m.getInstitutionId().equals(selectedId));
            if (!stillValid) {
                session.removeAttribute(ACTIVE_INSTITUTION_SESSION_ATTR);
                auditService.recordSecurityEventInNewTx(
                        principal.userId(), "CROSS_TENANT_ACCESS_ATTEMPT", "WARN", "INSTITUTION", String.valueOf(selectedId),
                        Map.of("reason", "MEMBERSHIP_REVOKED")
                );
                throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Institution membership is no longer active");
            }
            return Optional.of(List.of(selectedId));
        }

        if (memberships.size() == 1) {
            return Optional.of(List.of(memberships.getFirst().getInstitutionId()));
        }

        Optional<UserInstitutionEntity> primary = memberships.stream().filter(UserInstitutionEntity::isPrimary).findFirst();
        if (primary.isPresent()) {
            return Optional.of(List.of(primary.get().getInstitutionId()));
        }

        throw new DomainException(
                HttpStatus.BAD_REQUEST,
                "Active Institution Required",
                "Multiple institutions assigned; select active institution first"
        );
    }

    public InstitutionEntity resolveInstitutionForCreate(
            AuthenticatedPrincipal principal,
            String requestedCode,
            HttpSession session
    ) {
        Optional<List<Long>> scoped = resolveScopedInstitutionIds(principal, session);
        if (scoped.isEmpty() || scoped.get().isEmpty()) {
            throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Role cannot register institution instruments");
        }
        Long instPkId = scoped.get().getFirst();
        InstitutionEntity institution = institutionRepo.findById(instPkId)
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "Institution Not Found", "Institution missing"));

        if (requestedCode != null && !requestedCode.isBlank()
                && !institution.getCode().equalsIgnoreCase(requestedCode.strip())) {
            auditService.recordSecurityEventInNewTx(
                    principal.userId(), "CROSS_TENANT_ACCESS_ATTEMPT", "WARN", "INSTITUTION", requestedCode.strip(),
                    Map.of("action", "REGISTER_INSTRUMENT", "authorizedCode", institution.getCode())
            );
            throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Cannot register instrument for another institution");
        }
        return institution;
    }

    public FdrInstrumentEntity findInstrumentInScopeOrThrow(
            Long instrumentId,
            AuthenticatedPrincipal principal,
            HttpSession session
    ) {
        Optional<List<Long>> scoped = resolveScopedInstitutionIds(principal, session);
        if (scoped.isEmpty()) {
            return instrumentRepo.findById(instrumentId)
                    .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "Instrument Not Found", "Instrument not found"));
        }

        Optional<FdrInstrumentEntity> match = instrumentRepo.findByIdAndInstitutionPkIdIn(instrumentId, scoped.get());
        if (match.isPresent()) {
            return match.get();
        }

        auditService.recordSecurityEventInNewTx(
                principal.userId(), "CROSS_TENANT_ACCESS_ATTEMPT", "WARN", "FDR_INSTRUMENT", String.valueOf(instrumentId),
                Map.of("authorizedInstitutions", scoped.get().toString())
        );
        throw new DomainException(HttpStatus.NOT_FOUND, "Instrument Not Found", "Instrument not found");
    }

    public List<Long> getActiveInstitutionIds(Long userId) {
        return userInstitutionRepo.findByUserIdAndStatusAndRevokedAtIsNull(userId, "ACTIVE").stream()
                .map(UserInstitutionEntity::getInstitutionId)
                .toList();
    }
}
