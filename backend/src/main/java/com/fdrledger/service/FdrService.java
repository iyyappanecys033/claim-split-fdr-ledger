package com.fdrledger.service;

import com.fdrledger.api.dto.ApiDtos.*;
import com.fdrledger.config.ActorContext;
import com.fdrledger.domain.model.*;
import com.fdrledger.domain.service.LifecycleStateMachine;
import com.fdrledger.persistence.entity.*;
import com.fdrledger.persistence.repository.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class FdrService {

    private final FdrInstrumentRepository instrumentRepository;
    private final FdrClaimRepository claimRepository;
    private final FdrAttestationRepository attestationRepository;
    private final ReleaseApprovalRepository releaseApprovalRepository;
    private final DiscrepancySyncService discrepancySyncService;
    private final LifecycleStateMachine stateMachine;
    private final LedgerService ledgerService;

    public FdrService(
            FdrInstrumentRepository instrumentRepository,
            FdrClaimRepository claimRepository,
            FdrAttestationRepository attestationRepository,
            ReleaseApprovalRepository releaseApprovalRepository,
            DiscrepancySyncService discrepancySyncService,
            LifecycleStateMachine stateMachine,
            LedgerService ledgerService
    ) {
        this.instrumentRepository = instrumentRepository;
        this.claimRepository = claimRepository;
        this.attestationRepository = attestationRepository;
        this.releaseApprovalRepository = releaseApprovalRepository;
        this.discrepancySyncService = discrepancySyncService;
        this.stateMachine = stateMachine;
        this.ledgerService = ledgerService;
    }

    @Transactional
    public InstrumentSummaryResponse registerInstrument(CreateInstrumentRequest req, ActorContext actor) {
        requireRole(actor, Role.INSTITUTION_USER);
        FdrInstrumentEntity entity = new FdrInstrumentEntity();
        entity.setInstitutionId(req.institutionId().strip());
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
                    "Instrument already exists for institutionId=" + req.institutionId() + ", fdrRefNo=" + req.fdrRefNo()
            );
        }
    }

    @Transactional(readOnly = true)
    public List<InstrumentSummaryResponse> listInstruments() {
        return instrumentRepository.findAllByOrderByIdDesc().stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public InstrumentDetailResponse getInstrumentDetail(Long id) {
        FdrInstrumentEntity inst = findInstrumentOrThrow(id);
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

    @Transactional
    public ClaimResponse submitManualClaim(Long instrumentId, SubmitClaimRequest req, ActorContext actor) {
        requireRole(actor, Role.INSTITUTION_USER);
        return saveClaimRevision(instrumentId, req, ClaimSource.MANUAL, null, false, actor.actorId());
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

    @Transactional
    public InstrumentSummaryResponse requestRelease(Long instrumentId, ReleaseRequestBody body, ActorContext actor) {
        requireRole(actor, Role.INSTITUTION_USER);
        FdrInstrumentEntity inst = findInstrumentOrThrow(instrumentId);

        ReleaseApprovalEntity reqEntity = new ReleaseApprovalEntity();
        reqEntity.setInstrumentId(instrumentId);
        reqEntity.setApproverId(actor.actorId());
        reqEntity.setDecision(ReleaseDecisionType.REQUESTED);
        reqEntity.setReason(body != null ? body.reason() : null);
        releaseApprovalRepository.save(reqEntity);

        LifecycleState nextState = stateMachine.onReleaseRequested(inst.getLifecycleState());
        inst.setLifecycleState(nextState);
        instrumentRepository.save(inst);

        ledgerService.append(instrumentId, "RELEASE_REQUESTED", Map.of(
                "actorId", actor.actorId(),
                "instrumentId", instrumentId,
                "lifecycleState", nextState.name()
        ));

        return toSummary(inst);
    }

    @Transactional
    public InstrumentSummaryResponse decideRelease(Long instrumentId, ReleaseDecisionRequest req, ActorContext actor) {
        requireRole(actor, Role.REGULATOR_APPROVER);
        if (req.decision() == ReleaseDecisionType.REQUESTED) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Decision", "Decision must be APPROVED or REJECTED");
        }

        FdrInstrumentEntity inst = findInstrumentOrThrow(instrumentId);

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

        boolean hasAttestation = attestationRepository.findTopByInstrumentIdOrderByAsOfTsDesc(instrumentId).isPresent();
        List<DiscrepancyResponse> openDiscrepancies = discrepancySyncService.getOpenDiscrepancies(instrumentId);
        if (!stateMachine.canRelease(inst.getLifecycleState(), hasAttestation, openDiscrepancies.size())) {
            throw new DomainException(
                    HttpStatus.CONFLICT,
                    "Release Gate Failed",
                    "Cannot release instrument: state=" + inst.getLifecycleState()
                            + ", hasAttestation=" + hasAttestation
                            + ", openDiscrepancies=" + openDiscrepancies.size()
            );
        }

        ReleaseApprovalEntity approval = new ReleaseApprovalEntity();
        approval.setInstrumentId(instrumentId);
        approval.setApproverId(actor.actorId());
        approval.setDecision(ReleaseDecisionType.APPROVED);
        approval.setReason(req.reason());
        releaseApprovalRepository.save(approval);

        inst.setLifecycleState(LifecycleState.RELEASED);
        instrumentRepository.save(inst);

        ledgerService.append(instrumentId, "RELEASE_APPROVED", Map.of(
                "actorId", actor.actorId(),
                "instrumentId", instrumentId,
                "lifecycleState", LifecycleState.RELEASED.name()
        ));
        return toSummary(inst);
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
