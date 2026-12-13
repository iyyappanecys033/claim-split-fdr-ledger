package com.fdrledger.service;

import com.fdrledger.api.dto.ApiDtos.*;
import com.fdrledger.config.ActorContext;
import com.fdrledger.domain.model.*;
import com.fdrledger.domain.service.LifecycleStateMachine;
import com.fdrledger.persistence.entity.*;
import com.fdrledger.persistence.repository.*;
import com.fdrledger.security.AuthenticatedPrincipal;
import com.fdrledger.security.SecurityAuditService;
import com.fdrledger.security.TenantAccessService;
import jakarta.servlet.http.HttpSession;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
public class FdrService {

    private final FdrInstrumentRepository instrumentRepository;
    private final InstitutionRepository institutionRepository;
    private final FdrClaimRepository claimRepository;
    private final FdrAttestationRepository attestationRepository;
    private final ReleaseApprovalRepository releaseApprovalRepository;
    private final ReleaseGovernanceCaseRepository governanceCaseRepository;
    private final ReleaseEvidenceService releaseEvidenceService;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserInstitutionRepository userInstitutionRepository;
    private final SecurityAuditService securityAuditService;
    private final DiscrepancySyncService discrepancySyncService;
    private final LifecycleStateMachine stateMachine;
    private final LedgerService ledgerService;
    private final TenantAccessService tenantAccessService;
    private final TransactionTemplate txTemplate;

    public FdrService(
            FdrInstrumentRepository instrumentRepository,
            InstitutionRepository institutionRepository,
            FdrClaimRepository claimRepository,
            FdrAttestationRepository attestationRepository,
            ReleaseApprovalRepository releaseApprovalRepository,
            ReleaseGovernanceCaseRepository governanceCaseRepository,
            ReleaseEvidenceService releaseEvidenceService,
            UserRepository userRepository,
            UserRoleRepository userRoleRepository,
            UserInstitutionRepository userInstitutionRepository,
            SecurityAuditService securityAuditService,
            DiscrepancySyncService discrepancySyncService,
            LifecycleStateMachine stateMachine,
            LedgerService ledgerService,
            TenantAccessService tenantAccessService,
            PlatformTransactionManager transactionManager
    ) {
        this.instrumentRepository = instrumentRepository;
        this.institutionRepository = institutionRepository;
        this.claimRepository = claimRepository;
        this.attestationRepository = attestationRepository;
        this.releaseApprovalRepository = releaseApprovalRepository;
        this.governanceCaseRepository = governanceCaseRepository;
        this.releaseEvidenceService = releaseEvidenceService;
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.userInstitutionRepository = userInstitutionRepository;
        this.securityAuditService = securityAuditService;
        this.discrepancySyncService = discrepancySyncService;
        this.stateMachine = stateMachine;
        this.ledgerService = ledgerService;
        this.tenantAccessService = tenantAccessService;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    @PreAuthorize("@authz.hasPermission('FDR_CREATE')")
    @Transactional
    public InstrumentSummaryResponse registerInstrument(CreateInstrumentRequest req, ActorContext actor, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        InstitutionEntity institution;
        if (principal != null) {
            institution = tenantAccessService.resolveInstitutionForCreate(principal, req.institutionId(), session);
        } else {
            requireRole(actor, Role.INSTITUTION_USER);
            String code = req.institutionId().strip();
            institution = institutionRepository.findByCode(code)
                    .orElseGet(() -> {
                        InstitutionEntity created = new InstitutionEntity();
                        created.setCode(code);
                        created.setName("PROVISIONAL - " + code);
                        created.setStatus("PROVISIONAL");
                        return institutionRepository.saveAndFlush(created);
                    });
        }

        FdrInstrumentEntity entity = new FdrInstrumentEntity();
        entity.setInstitutionId(institution.getCode());
        entity.setInstitutionPkId(institution.getId());
        entity.setFdrRefNo(req.fdrRefNo().strip());
        entity.setLifecycleState(LifecycleState.UNATTESTED);
        entity.setExtractionStatus(ExtractionStatus.NONE);
        try {
            FdrInstrumentEntity saved = instrumentRepository.saveAndFlush(entity);
            return toSummary(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new DomainException(
                    HttpStatus.CONFLICT,
                    "Duplicate Instrument",
                    "Instrument already exists for institutionId=" + institution.getCode() + ", fdrRefNo=" + req.fdrRefNo()
            );
        }
    }

    @PreAuthorize("@authz.hasPermission('FDR_READ')")
    @Transactional(readOnly = true)
    public List<InstrumentSummaryResponse> listInstruments(HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        if (principal != null) {
            Optional<List<Long>> scoped = tenantAccessService.resolveScopedInstitutionIds(principal, session);
            if (scoped.isPresent()) {
                return instrumentRepository.findByInstitutionPkIdInOrderByIdDesc(scoped.get()).stream()
                        .map(this::toSummary)
                        .toList();
            }
        }
        return instrumentRepository.findAllByOrderByIdDesc().stream()
                .map(this::toSummary)
                .toList();
    }

    @PreAuthorize("@authz.hasPermission('FDR_READ')")
    @Transactional(readOnly = true)
    public InstrumentDetailResponse getInstrumentDetail(Long id, HttpSession session) {
        FdrInstrumentEntity inst = findInstrumentInScopeOrThrow(id, session);
        List<ClaimResponse> claimHistory = claimRepository.findByInstrumentIdOrderByClaimVersionDesc(id)
                .stream()
                .map(this::toClaimResponse)
                .toList();
        ClaimResponse latestClaim = claimHistory.isEmpty() ? null : claimHistory.getFirst();

        AttestationView latestAttestation = attestationRepository.findTopByInstrumentIdOrderByAsOfTsDesc(id)
                .map(this::toAttestationView)
                .orElse(null);

        List<DiscrepancyResponse> openDiscrepancies = discrepancySyncService.getOpenDiscrepancies(id);
        List<ReleaseApprovalView> releaseHistory = releaseApprovalRepository
                .findByInstrumentIdOrderByDecidedAtDesc(id).stream()
                .map(r -> new ReleaseApprovalView(r.getId(), r.getApproverId(), r.getDecision(), r.getReason(), r.getDecidedAt()))
                .toList();

        return new InstrumentDetailResponse(
                inst.getId(),
                inst.getInstitutionId(),
                inst.getFdrRefNo(),
                inst.getLifecycleState(),
                inst.getExtractionStatus(),
                inst.getVersion(),
                latestClaim,
                claimHistory,
                latestAttestation,
                openDiscrepancies,
                releaseHistory
        );
    }

    @PreAuthorize("@authz.hasPermission('FDR_UPDATE_CLAIM')")
    @Transactional
    public ClaimResponse submitManualClaim(Long instrumentId, SubmitClaimRequest req, ActorContext actor, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        String actorId;
        if (principal != null) {
            tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session);
            actorId = String.valueOf(principal.userId());
        } else {
            requireRole(actor, Role.INSTITUTION_USER);
            actorId = actor.actorId();
        }
        return saveClaimRevision(instrumentId, req, ClaimSource.MANUAL, null, false, actorId);
    }

    /**
     * Appends a new claim revision without ever mutating fdr_attestations or lifecycle_state.
     */
    @Transactional
    public ClaimResponse saveClaimRevision(
            Long instrumentId,
            SubmitClaimRequest req,
            ClaimSource source,
            String confidenceJson,
            boolean needsReview,
            String createdBy
    ) {
        FdrInstrumentEntity inst = findInstrumentOrThrow(instrumentId);
        int nextVersion = claimRepository.findMaxClaimVersion(instrumentId) + 1;

        FdrClaimEntity claim = new FdrClaimEntity();
        claim.setInstrumentId(inst.getId());
        claim.setClaimVersion(nextVersion);
        claim.setFdrRefNo(req.fdrRefNo() != null ? req.fdrRefNo().strip() : inst.getFdrRefNo());
        claim.setBankCode(req.bankCode().strip().toUpperCase());
        claim.setAmountPaise(req.amountPaise());
        claim.setIssueDate(req.issueDate());
        claim.setMaturityDate(req.maturityDate());
        claim.setSource(source);
        claim.setConfidenceJson(confidenceJson);
        claim.setNeedsReview(needsReview);
        claim.setCreatedBy(createdBy);

        FdrClaimEntity saved = claimRepository.save(claim);
        discrepancySyncService.recompute(instrumentId);
        return toClaimResponse(saved);
    }

    @PreAuthorize("@authz.hasPermission('RELEASE_REQUEST')")
    @Transactional
    public InstrumentSummaryResponse requestRelease(Long instrumentId, ReleaseRequestBody body, ActorContext actor, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        FdrInstrumentEntity inst;
        String actorId;
        if (principal != null) {
            UserEntity requester = requireActiveUser(principal.userId());
            tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session);
            inst = lockInstrumentOrThrow(instrumentId);
            actorId = String.valueOf(requester.getId());

            LifecycleState nextState = stateMachine.onReleaseRequested(inst.getLifecycleState());
            inst.setLifecycleState(nextState);
            instrumentRepository.save(inst);

            ReleaseGovernanceCaseEntity govCase = new ReleaseGovernanceCaseEntity();
            govCase.setInstrumentId(inst.getId());
            govCase.setInstitutionPkId(inst.getInstitutionPkId());
            govCase.setRequesterUserId(requester.getId());
            govCase.setRequestReason(body != null ? body.reason() : null);
            govCase.setStatus(ReleaseGovernanceStatus.REQUESTED);
            governanceCaseRepository.save(govCase);
        } else {
            requireRole(actor, Role.INSTITUTION_USER);
            inst = lockInstrumentOrThrow(instrumentId);
            actorId = actor.actorId();

            LifecycleState nextState = stateMachine.onReleaseRequested(inst.getLifecycleState());
            inst.setLifecycleState(nextState);
            instrumentRepository.save(inst);
        }

        ReleaseApprovalEntity reqEntity = new ReleaseApprovalEntity();
        reqEntity.setInstrumentId(instrumentId);
        reqEntity.setApproverId(actorId);
        reqEntity.setDecision(ReleaseDecisionType.REQUESTED);
        reqEntity.setReason(body != null ? body.reason() : null);
        releaseApprovalRepository.save(reqEntity);

        ledgerService.append(instrumentId, "RELEASE_REQUESTED", Map.of(
                "actorId", actorId,
                "instrumentId", instrumentId,
                "lifecycleState", inst.getLifecycleState().name()
        ));

        return toSummary(inst);
    }

    @PreAuthorize("@authz.hasPermission('RELEASE_REVIEW')")
    public InstrumentSummaryResponse reviewRelease(Long instrumentId, ReleaseDecisionRequest req, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        if (principal == null) {
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Authenticated reviewer session required");
        }
        if (req.decision() == ReleaseDecisionType.REQUESTED) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Decision", "Review decision must be APPROVED or REJECTED");
        }

        try {
            return txTemplate.execute(status -> {
                UserEntity reviewer = requireActiveUser(principal.userId());
                tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session);
                FdrInstrumentEntity inst = lockInstrumentOrThrow(instrumentId);

                if (inst.getLifecycleState() != LifecycleState.RELEASE_REQUESTED) {
                    throw new DomainException(HttpStatus.CONFLICT, "Invalid State", "Instrument must be in RELEASE_REQUESTED state");
                }

                ReleaseGovernanceCaseEntity govCase = governanceCaseRepository
                        .findTopByInstrumentIdAndStatusOrderByIdDesc(instrumentId, ReleaseGovernanceStatus.REQUESTED)
                        .orElseThrow(() -> new DomainException(HttpStatus.CONFLICT, "Conflict", "No pending release request governance case found"));

                if (Objects.equals(govCase.getRequesterUserId(), reviewer.getId())) {
                    throw new ReleaseBlockedException(
                            new DomainException(HttpStatus.FORBIDDEN, "Separation of Duties Violation",
                                    "Requester cannot review their own release request"),
                            "SOD_VIOLATION_REQUESTER_IS_REVIEWER",
                            reviewer.getId(),
                            Map.of("instrumentId", instrumentId, "reason", "SOD_VIOLATION_REQUESTER_IS_REVIEWER", "actorUserId", reviewer.getId()),
                            true,
                            "REVIEW",
                            Map.of("stage", "REVIEW", "requesterUserId", govCase.getRequesterUserId())
                    );
                }

                requireActiveUser(govCase.getRequesterUserId());

                Instant now = Instant.now();
                govCase.setReviewerUserId(reviewer.getId());
                govCase.setReviewDecision(req.decision());
                govCase.setReviewReason(req.reason());
                govCase.setReviewedAt(now);
                govCase.setStatus(req.decision() == ReleaseDecisionType.APPROVED
                        ? ReleaseGovernanceStatus.REVIEWED_APPROVED
                        : ReleaseGovernanceStatus.REVIEW_REJECTED);
                governanceCaseRepository.save(govCase);

                String eventType = req.decision() == ReleaseDecisionType.APPROVED
                        ? "RELEASE_REVIEWED"
                        : "RELEASE_REVIEW_REJECTED";
                ledgerService.append(instrumentId, eventType, Map.of(
                        "reviewerUserId", reviewer.getId(),
                        "requesterUserId", govCase.getRequesterUserId(),
                        "decision", req.decision().name(),
                        "reason", req.reason() != null ? req.reason() : ""
                ));

                return toSummary(inst);
            });
        } catch (ReleaseBlockedException ex) {
            recordReleaseBlockedAfterRollback(instrumentId, ex);
            throw ex.domainException;
        }
    }

    @PreAuthorize("@authz.hasPermission('RELEASE_APPROVE')")
    public InstrumentSummaryResponse decideRelease(Long instrumentId, ReleaseDecisionRequest req, ActorContext actor, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        if (req.decision() == ReleaseDecisionType.REQUESTED) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Decision", "Decision must be APPROVED or REJECTED");
        }

        try {
            return txTemplate.execute(status -> {
                if (principal == null) {
                    requireRole(actor, Role.REGULATOR_APPROVER);
                    FdrInstrumentEntity inst = lockInstrumentOrThrow(instrumentId);
                    if (req.decision() == ReleaseDecisionType.REJECTED) {
                        ReleaseApprovalEntity approval = new ReleaseApprovalEntity();
                        approval.setInstrumentId(instrumentId);
                        approval.setApproverId(actor.actorId());
                        approval.setDecision(ReleaseDecisionType.REJECTED);
                        approval.setReason(req.reason());
                        releaseApprovalRepository.save(approval);

                        ledgerService.append(instrumentId, "RELEASE_REJECTED", Map.of(
                                "actorId", actor.actorId(),
                                "instrumentId", instrumentId,
                                "reason", req.reason() == null ? "" : req.reason()
                        ));
                        return toSummary(inst);
                    }
                    throw new ReleaseBlockedException(
                            new DomainException(
                                    HttpStatus.CONFLICT,
                                    "Release Gate Failed",
                                    "Release approval requires authenticated three-person governance and verified bank release evidence"
                            ),
                            "MISSING_GOVERNANCE_AND_EVIDENCE",
                            null,
                            Map.of("reason", "MISSING_GOVERNANCE_AND_EVIDENCE", "actorId", actor.actorId()),
                            false,
                            null,
                            null
                    );
                }

                UserEntity approver = requireActiveUser(principal.userId());
                tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session);
                FdrInstrumentEntity inst = lockInstrumentOrThrow(instrumentId);

                if (inst.getLifecycleState() != LifecycleState.RELEASE_REQUESTED) {
                    throw blocked(HttpStatus.CONFLICT, "Conflict", "Instrument must be in RELEASE_REQUESTED state",
                            instrumentId, approver.getId(), "INVALID_LIFECYCLE_STATE");
                }

                ReleaseGovernanceCaseEntity govCase = governanceCaseRepository
                        .findTopByInstrumentIdOrderByIdDesc(instrumentId)
                        .orElseThrow(() -> blocked(HttpStatus.CONFLICT, "Conflict",
                                "No release governance case found for instrument",
                                instrumentId, approver.getId(), "MISSING_GOVERNANCE_CASE"));

                if (req.decision() == ReleaseDecisionType.REJECTED) {
                    Instant now = Instant.now();
                    govCase.setApproverUserId(approver.getId());
                    govCase.setApprovalDecision(ReleaseDecisionType.REJECTED);
                    govCase.setApprovalReason(req.reason());
                    govCase.setDecidedAt(now);
                    govCase.setStatus(ReleaseGovernanceStatus.REJECTED);
                    governanceCaseRepository.save(govCase);

                    ReleaseApprovalEntity approval = new ReleaseApprovalEntity();
                    approval.setInstrumentId(instrumentId);
                    approval.setApproverId(String.valueOf(approver.getId()));
                    approval.setDecision(ReleaseDecisionType.REJECTED);
                    approval.setReason(req.reason());
                    releaseApprovalRepository.save(approval);

                    ledgerService.append(instrumentId, "RELEASE_REJECTED", Map.of(
                            "approverUserId", approver.getId(),
                            "instrumentId", instrumentId,
                            "reason", req.reason() == null ? "" : req.reason()
                    ));
                    return toSummary(inst);
                }

                if (govCase.getStatus() != ReleaseGovernanceStatus.REVIEWED_APPROVED) {
                    throw blocked(HttpStatus.CONFLICT, "Conflict",
                            "Release requires an independent approved regulatory review before final decision",
                            instrumentId, approver.getId(), "INDEPENDENT_REVIEW_NOT_APPROVED");
                }

                Long requesterId = govCase.getRequesterUserId();
                Long reviewerId = govCase.getReviewerUserId();
                Long approverId = approver.getId();

                if (requesterId == null || reviewerId == null) {
                    throw blocked(HttpStatus.CONFLICT, "Conflict",
                            "Requester and reviewer identities are required",
                            instrumentId, approverId, "MISSING_ACTOR_IDENTITY");
                }

                if (Objects.equals(requesterId, reviewerId)
                        || Objects.equals(requesterId, approverId)
                        || Objects.equals(reviewerId, approverId)) {
                    throw new ReleaseBlockedException(
                            new DomainException(HttpStatus.FORBIDDEN, "Separation of Duties Violation",
                                    "Requester, reviewer, and approver must be three distinct active users"),
                            "SOD_VIOLATION",
                            approverId,
                            Map.of("instrumentId", instrumentId, "actorUserId", approverId, "reason", "SOD_VIOLATION"),
                            true,
                            "DECISION",
                            Map.of("requesterUserId", requesterId, "reviewerUserId", reviewerId, "approverUserId", approverId)
                    );
                }

                // Revalidate all three actors are ACTIVE and still hold required persisted authorizations
                requireActiveUserAndPermission(requesterId, "RELEASE_REQUEST", instrumentId, approverId);
                if (!userInstitutionRepository.existsByUserIdAndInstitutionIdAndStatusAndRevokedAtIsNull(
                        requesterId, inst.getInstitutionPkId(), "ACTIVE")) {
                    throw blocked(HttpStatus.CONFLICT, "Conflict",
                            "Requester no longer holds active membership for this institution",
                            instrumentId, approverId, "REQUESTER_MEMBERSHIP_REVOKED");
                }
                requireActiveUserAndPermission(reviewerId, "RELEASE_REVIEW", instrumentId, approverId);
                requireActiveUserAndPermission(approverId, "RELEASE_APPROVE", instrumentId, approverId);

                Optional<FdrAttestationEntity> latestAttOpt = attestationRepository.findTopByInstrumentIdOrderByAsOfTsDesc(instrumentId);
                boolean validAttestation = latestAttOpt.isPresent()
                        && latestAttOpt.get().getAttestedStatus() != AttestedStatus.SUSPENDED
                        && latestAttOpt.get().getAttestedStatus() != AttestedStatus.CLOSED;
                List<DiscrepancyResponse> openDiscrepancies = discrepancySyncService.getOpenDiscrepancies(instrumentId);

                if (!stateMachine.canRelease(inst.getLifecycleState(), validAttestation, openDiscrepancies.size())) {
                    throw blocked(HttpStatus.CONFLICT, "Release Gate Failed",
                            "Cannot release instrument: state=" + inst.getLifecycleState()
                                    + ", validAttestation=" + validAttestation
                                    + ", openDiscrepancies=" + openDiscrepancies.size(),
                            instrumentId, approverId, "ATTESTATION_OR_DISCREPANCY_GATE_FAILED");
                }

                if (!releaseEvidenceService.hasValidVerifiedEvidence(instrumentId, inst.getInstitutionPkId())) {
                    throw blocked(HttpStatus.CONFLICT, "Conflict",
                            "Valid, non-revoked, non-expired bank release evidence is required",
                            instrumentId, approverId, "MISSING_VERIFIED_BANK_EVIDENCE");
                }

                Instant now = Instant.now();
                govCase.setApproverUserId(approverId);
                govCase.setApprovalDecision(ReleaseDecisionType.APPROVED);
                govCase.setApprovalReason(req.reason());
                govCase.setDecidedAt(now);
                govCase.setStatus(ReleaseGovernanceStatus.APPROVED);
                governanceCaseRepository.save(govCase);

                ReleaseApprovalEntity approval = new ReleaseApprovalEntity();
                approval.setInstrumentId(instrumentId);
                approval.setApproverId(String.valueOf(approverId));
                approval.setDecision(ReleaseDecisionType.APPROVED);
                approval.setReason(req.reason());
                releaseApprovalRepository.save(approval);

                inst.setLifecycleState(LifecycleState.RELEASED);
                instrumentRepository.save(inst);

                ledgerService.append(instrumentId, "RELEASE_APPROVED", Map.of(
                        "requesterUserId", requesterId,
                        "reviewerUserId", reviewerId,
                        "approverUserId", approverId,
                        "instrumentId", instrumentId,
                        "lifecycleState", LifecycleState.RELEASED.name()
                ));
                return toSummary(inst);
            });
        } catch (ReleaseBlockedException ex) {
            recordReleaseBlockedAfterRollback(instrumentId, ex);
            throw ex.domainException;
        }
    }

    private FdrInstrumentEntity lockInstrumentOrThrow(Long instrumentId) {
        return instrumentRepository.findByIdForUpdate(instrumentId)
                .orElseThrow(() -> new DomainException(
                        HttpStatus.NOT_FOUND, "Instrument Not Found", "No FDR instrument with id=" + instrumentId
                ));
    }

    private UserEntity requireActiveUser(Long userId) {
        return userRepository.findById(userId)
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Active user account required"));
    }

    private void requireActiveUserAndPermission(Long userId, String permissionCode, Long instrumentId, Long actorId) {
        Optional<UserEntity> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty() || userOpt.get().getStatus() != UserStatus.ACTIVE) {
            throw blocked(HttpStatus.CONFLICT, "Conflict", "Governance actor is no longer active",
                    instrumentId, actorId, "ACTOR_NOT_ACTIVE_" + userId);
        }
        List<String> perms = userRoleRepository.findActivePermissionCodesByUserId(userId);
        if (!perms.contains(permissionCode)) {
            throw blocked(HttpStatus.CONFLICT, "Conflict",
                    "Governance actor no longer holds required permission: " + permissionCode,
                    instrumentId, actorId, "ACTOR_MISSING_PERMISSION_" + permissionCode);
        }
    }

    private ReleaseBlockedException blocked(
            HttpStatus status,
            String title,
            String detail,
            Long instrumentId,
            Long actorId,
            String reason
    ) {
        return new ReleaseBlockedException(
                new DomainException(status, title, detail),
                reason,
                actorId,
                Map.of("instrumentId", instrumentId, "actorUserId", actorId != null ? actorId : 0L, "reason", reason),
                false,
                null,
                null
        );
    }

    private void recordReleaseBlockedAfterRollback(Long instrumentId, ReleaseBlockedException ex) {
        ledgerService.appendInNewTransaction(instrumentId, "RELEASE_BLOCKED", ex.ledgerPayload);
        if (ex.sodViolation) {
            securityAuditService.recordSecurityEventInNewTx(
                    ex.actorUserId, "SOD_VIOLATION", "HIGH", "FDR_INSTRUMENT", String.valueOf(instrumentId),
                    ex.sodDetails
            );
        }
    }

    private static final class ReleaseBlockedException extends RuntimeException {
        private final DomainException domainException;
        private final Long actorUserId;
        private final Map<String, Object> ledgerPayload;
        private final boolean sodViolation;
        private final Map<String, Object> sodDetails;

        private ReleaseBlockedException(
                DomainException domainException,
                String reason,
                Long actorUserId,
                Map<String, Object> ledgerPayload,
                boolean sodViolation,
                String ignoredStage,
                Map<String, Object> sodDetails
        ) {
            super(reason, domainException);
            this.domainException = domainException;
            this.actorUserId = actorUserId;
            this.ledgerPayload = ledgerPayload;
            this.sodViolation = sodViolation;
            this.sodDetails = sodDetails;
        }
    }

    public FdrInstrumentEntity findInstrumentInScopeOrThrow(Long id, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        if (principal != null) {
            return tenantAccessService.findInstrumentInScopeOrThrow(id, principal, session);
        }
        return findInstrumentOrThrow(id);
    }

    public FdrInstrumentEntity findInstrumentOrThrow(Long id) {
        return instrumentRepository.findById(id)
                .orElseThrow(() -> new DomainException(
                        HttpStatus.NOT_FOUND,
                        "Instrument Not Found",
                        "No FDR instrument with id=" + id
                ));
    }

    private void requireRole(ActorContext actor, Role required) {
        if (actor == null || actor.role() != required) {
            throw new DomainException(
                    HttpStatus.FORBIDDEN,
                    "Forbidden",
                    "Action requires role " + required
            );
        }
    }

    private InstrumentSummaryResponse toSummary(FdrInstrumentEntity e) {
        return new InstrumentSummaryResponse(
                e.getId(),
                e.getInstitutionId(),
                e.getFdrRefNo(),
                e.getLifecycleState(),
                e.getExtractionStatus(),
                e.getCreatedAt()
        );
    }

    private ClaimResponse toClaimResponse(FdrClaimEntity c) {
        return new ClaimResponse(
                c.getId(),
                c.getClaimVersion(),
                c.getFdrRefNo(),
                c.getBankCode(),
                c.getAmountPaise(),
                c.getIssueDate(),
                c.getMaturityDate(),
                c.getSource(),
                c.getConfidenceJson(),
                c.isNeedsReview(),
                c.getCreatedBy(),
                c.getCreatedAt()
        );
    }

    private AttestationView toAttestationView(FdrAttestationEntity a) {
        return new AttestationView(
                a.getId(),
                a.getIdempotencyKey(),
                a.getAsOfTs(),
                a.getBankCode(),
                a.getAmountPaise(),
                a.getIssueDate(),
                a.getMaturityDate(),
                a.getAttestedStatus(),
                a.getPayloadDigest(),
                a.getCreatedAt()
        );
    }
}
