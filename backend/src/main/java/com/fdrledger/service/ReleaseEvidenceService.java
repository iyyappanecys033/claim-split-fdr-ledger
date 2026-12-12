package com.fdrledger.service;

import com.fdrledger.config.AppProperties;
import com.fdrledger.domain.model.AttestedStatus;
import com.fdrledger.domain.model.BankVerifierStatus;
import com.fdrledger.domain.model.ReleaseEvidenceStatus;
import com.fdrledger.domain.model.UserStatus;
import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.persistence.entity.BankVerifierEntity;
import com.fdrledger.persistence.entity.FdrAttestationEntity;
import com.fdrledger.persistence.entity.FdrInstrumentEntity;
import com.fdrledger.persistence.entity.ReleaseEvidenceEntity;
import com.fdrledger.persistence.entity.UserEntity;
import com.fdrledger.persistence.repository.BankVerifierRepository;
import com.fdrledger.persistence.repository.FdrAttestationRepository;
import com.fdrledger.persistence.repository.FdrInstrumentRepository;
import com.fdrledger.persistence.repository.ReleaseEvidenceRepository;
import com.fdrledger.persistence.repository.UserRepository;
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
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ReleaseEvidenceService {

    public record SubmitEvidenceRequest(
            String evidenceType,
            String payloadDigest,
            String notes,
            Instant expiresAt
    ) {}

    public record MachineBankEvidenceRequest(
            Long instrumentId,
            String bankCode,
            String evidenceType,
            String payloadDigest,
            String notes,
            Instant expiresAt
    ) {}

    public record ReleaseEvidenceView(
            Long id,
            Long instrumentId,
            Long institutionPkId,
            String keyId,
            String evidenceType,
            ReleaseEvidenceStatus verificationStatus,
            String verifiedByPrincipal,
            Instant verifiedAt,
            String payloadDigest,
            String notes,
            Instant revokedAt,
            String revocationReason,
            Instant expiresAt,
            Instant createdAt
    ) {}

    private final ReleaseEvidenceRepository evidenceRepo;
    private final FdrInstrumentRepository instrumentRepo;
    private final FdrAttestationRepository attestationRepo;
    private final BankVerifierRepository bankVerifierRepo;
    private final BankVerifierService bankVerifierService;
    private final UserRepository userRepo;
    private final TenantAccessService tenantAccessService;
    private final CanonicalJsonService canonicalJsonService;
    private final LedgerService ledgerService;
    private final SecurityAuditService auditService;
    private final AppProperties properties;
    private final TransactionTemplate txTemplate;
    private final TransactionTemplate readTxTemplate;

    public ReleaseEvidenceService(
            ReleaseEvidenceRepository evidenceRepo,
            FdrInstrumentRepository instrumentRepo,
            FdrAttestationRepository attestationRepo,
            BankVerifierRepository bankVerifierRepo,
            BankVerifierService bankVerifierService,
            UserRepository userRepo,
            TenantAccessService tenantAccessService,
            CanonicalJsonService canonicalJsonService,
            LedgerService ledgerService,
            SecurityAuditService auditService,
            AppProperties properties,
            PlatformTransactionManager txManager
    ) {
        this.evidenceRepo = evidenceRepo;
        this.instrumentRepo = instrumentRepo;
        this.attestationRepo = attestationRepo;
        this.bankVerifierRepo = bankVerifierRepo;
        this.bankVerifierService = bankVerifierService;
        this.userRepo = userRepo;
        this.tenantAccessService = tenantAccessService;
        this.canonicalJsonService = canonicalJsonService;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.properties = properties;
        this.txTemplate = new TransactionTemplate(txManager);
        this.readTxTemplate = new TransactionTemplate(txManager);
        this.readTxTemplate.setReadOnly(true);
    }

    @PreAuthorize("@authz.hasPermission('BANK_ATTESTATION_SUBMIT')")
    @Transactional
    public ReleaseEvidenceView submitByAuthenticatedUser(
            Long instrumentId,
            SubmitEvidenceRequest req,
            HttpSession session
    ) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        if (principal == null) {
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Authenticated BANK_VERIFIER session required");
        }
        UserEntity user = userRepo.findById(principal.userId())
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Active user required"));

        FdrInstrumentEntity inst = tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session);
        if (req.expiresAt() != null && !req.expiresAt().isAfter(Instant.now())) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Expiry", "Evidence expiresAt must be in the future");
        }

        Instant now = Instant.now();
        ReleaseEvidenceEntity entity = new ReleaseEvidenceEntity();
        entity.setInstrumentId(inst.getId());
        entity.setInstitutionPkId(inst.getInstitutionPkId());
        entity.setEvidenceType(req.evidenceType().strip());
        entity.setVerificationStatus(ReleaseEvidenceStatus.VERIFIED);
        entity.setVerifiedByPrincipal("USER:" + user.getId());
        entity.setVerifiedByUserId(user.getId());
        entity.setVerifiedAt(now);
        entity.setPayloadDigest(req.payloadDigest().strip());
        entity.setNotes(req.notes());
        entity.setExpiresAt(req.expiresAt());
        entity = evidenceRepo.save(entity);

        ledgerService.append(inst.getId(), "BANK_EVIDENCE_VERIFIED", Map.of(
                "evidenceId", entity.getId(),
                "evidenceType", entity.getEvidenceType(),
                "verifiedByPrincipal", entity.getVerifiedByPrincipal(),
                "payloadDigest", entity.getPayloadDigest()
        ));
        auditService.recordSecurityEvent(
                user.getId(), "BANK_EVIDENCE_VERIFIED", "INFO", "RELEASE_EVIDENCE", String.valueOf(entity.getId()),
                Map.of("instrumentId", inst.getId(), "evidenceType", entity.getEvidenceType())
        );

        return toView(entity);
    }

    /**
     * Machine-to-machine bank evidence submission with signed canonical envelope
     * (method, path, keyId, signedTimestamp, idempotencyKey, body), freshness window,
     * atomic DB-backed idempotency, and bank-to-instrument attestation binding.
     */
    public ReleaseEvidenceView submitByMachineBank(
            MachineBankEvidenceRequest req,
            String bankKeyId,
            String signatureHeader,
            String idempotencyKey,
            String signedTimestampHeader
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Missing Idempotency-Key", "Idempotency-Key header is required");
        }
        String normalizedIdemKey = idempotencyKey.strip();

        if (signedTimestampHeader == null || signedTimestampHeader.isBlank()) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", bankKeyId != null ? bankKeyId : "MISSING",
                    Map.of("reason", "MISSING_SIGNED_TIMESTAMP")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Bank authentication failed");
        }

        Instant signedTs;
        try {
            signedTs = Instant.parse(signedTimestampHeader.strip());
        } catch (DateTimeParseException ex) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", bankKeyId != null ? bankKeyId : "MISSING",
                    Map.of("reason", "INVALID_SIGNED_TIMESTAMP")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Bank authentication failed");
        }

        long maxSkew = (properties.attestation() != null && properties.attestation().maxEvidenceSkewSeconds() > 0)
                ? properties.attestation().maxEvidenceSkewSeconds()
                : 300L;
        Instant now = Instant.now();
        if (signedTs.isBefore(now.minusSeconds(maxSkew)) || signedTs.isAfter(now.plusSeconds(maxSkew))) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", bankKeyId != null ? bankKeyId : "MISSING",
                    Map.of("reason", "STALE_OR_FUTURE_TIMESTAMP")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Bank authentication failed");
        }

        String normalizedKeyId = bankKeyId != null ? bankKeyId.strip() : "";
        Map<String, Object> envelope = Map.of(
                "method", "POST",
                "path", "/api/bank/release-evidence",
                "keyId", normalizedKeyId,
                "signedTimestamp", signedTs.toString(),
                "idempotencyKey", normalizedIdemKey,
                "body", req
        );
        String canonicalEnvelope = canonicalJsonService.toCanonicalJson(envelope);
        BankVerifierEntity verifier = bankVerifierService.authenticateSignedPayload(
                normalizedKeyId, req.bankCode(), canonicalEnvelope, signatureHeader
        );

        try {
            return txTemplate.execute(status -> persistOrReplayMachineEvidence(req, verifier, normalizedIdemKey));
        } catch (DataIntegrityViolationException ex) {
            // Concurrent duplicate submission hit UNIQUE(idempotency_key)
            return readTxTemplate.execute(status -> resolveExistingIdempotentEvidence(req, normalizedIdemKey));
        }
    }

    private ReleaseEvidenceView persistOrReplayMachineEvidence(
            MachineBankEvidenceRequest req,
            BankVerifierEntity verifier,
            String normalizedIdemKey
    ) {
        FdrInstrumentEntity inst = instrumentRepo.findByIdForUpdate(req.instrumentId())
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "Not Found", "Instrument not found"));

        Optional<ReleaseEvidenceEntity> existingOpt = evidenceRepo.findByIdempotencyKey(normalizedIdemKey);
        if (existingOpt.isPresent()) {
            return validateAndReturnExisting(existingOpt.get(), req);
        }

        FdrAttestationEntity latestAtt = attestationRepo.findTopByInstrumentIdOrderByAsOfTsDesc(inst.getId())
                .orElseThrow(() -> {
                    auditService.recordSecurityEventInNewTx(
                            null, "BANK_EVIDENCE_REJECTED", "WARN", "FDR_INSTRUMENT", String.valueOf(inst.getId()),
                            Map.of("reason", "MISSING_ATTESTATION", "keyId", verifier.getKeyId())
                    );
                    return new DomainException(HttpStatus.CONFLICT, "Missing Attestation",
                            "Valid bank attestation is required before submitting release evidence");
                });

        if (latestAtt.getAttestedStatus() == AttestedStatus.SUSPENDED
                || latestAtt.getAttestedStatus() == AttestedStatus.CLOSED) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_EVIDENCE_REJECTED", "WARN", "FDR_INSTRUMENT", String.valueOf(inst.getId()),
                    Map.of("reason", "ATTESTATION_" + latestAtt.getAttestedStatus().name(), "keyId", verifier.getKeyId())
            );
            throw new DomainException(HttpStatus.CONFLICT, "Invalid Attestation State",
                    "Cannot accept release evidence for suspended or closed attestation");
        }

        if (!latestAtt.getBankCode().equalsIgnoreCase(verifier.getBankCode())) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_EVIDENCE_BANK_MISMATCH", "HIGH", "FDR_INSTRUMENT", String.valueOf(inst.getId()),
                    Map.of("keyId", verifier.getKeyId(), "verifierBank", verifier.getBankCode(),
                            "attestedBank", latestAtt.getBankCode())
            );
            throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden",
                    "Authenticated bank verifier does not match instrument's attested bank");
        }

        if (req.expiresAt() != null && !req.expiresAt().isAfter(Instant.now())) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Expiry", "Evidence expiresAt must be in the future");
        }

        Instant now = Instant.now();
        ReleaseEvidenceEntity entity = new ReleaseEvidenceEntity();
        entity.setInstrumentId(inst.getId());
        entity.setInstitutionPkId(inst.getInstitutionPkId());
        entity.setBankVerifierId(verifier.getId());
        entity.setKeyId(verifier.getKeyId());
        entity.setIdempotencyKey(normalizedIdemKey);
        entity.setEvidenceType(req.evidenceType().strip());
        entity.setVerificationStatus(ReleaseEvidenceStatus.VERIFIED);
        entity.setVerifiedByPrincipal("BANK_KEY:" + verifier.getKeyId());
        entity.setVerifiedAt(now);
        entity.setPayloadDigest(req.payloadDigest().strip());
        entity.setNotes(req.notes());
        entity.setExpiresAt(req.expiresAt());
        entity = evidenceRepo.saveAndFlush(entity);

        ledgerService.append(inst.getId(), "BANK_EVIDENCE_VERIFIED", Map.of(
                "evidenceId", entity.getId(),
                "evidenceType", entity.getEvidenceType(),
                "keyId", verifier.getKeyId(),
                "idempotencyKey", normalizedIdemKey,
                "payloadDigest", entity.getPayloadDigest()
        ));
        auditService.recordSecurityEvent(
                null, "BANK_EVIDENCE_VERIFIED", "INFO", "RELEASE_EVIDENCE", String.valueOf(entity.getId()),
                Map.of("instrumentId", inst.getId(), "keyId", verifier.getKeyId())
        );

        return toView(entity);
    }

    private ReleaseEvidenceView resolveExistingIdempotentEvidence(MachineBankEvidenceRequest req, String normalizedIdemKey) {
        ReleaseEvidenceEntity existing = evidenceRepo.findByIdempotencyKey(normalizedIdemKey)
                .orElseThrow(() -> new DomainException(HttpStatus.CONFLICT, "Conflict", "Concurrent idempotency conflict"));
        return validateAndReturnExisting(existing, req);
    }

    private ReleaseEvidenceView validateAndReturnExisting(ReleaseEvidenceEntity existing, MachineBankEvidenceRequest req) {
        if (!existing.getInstrumentId().equals(req.instrumentId())
                || !existing.getPayloadDigest().equals(req.payloadDigest().strip())
                || !existing.getEvidenceType().equals(req.evidenceType().strip())) {
            throw new DomainException(HttpStatus.CONFLICT, "Conflict", "Idempotency-Key already used for different evidence");
        }
        return toView(existing);
    }

    @PreAuthorize("@authz.hasPermission('BANK_ATTESTATION_SUBMIT') or @authz.hasPermission('SYSTEM_CONFIG_MANAGE')")
    @Transactional
    public ReleaseEvidenceView revoke(Long instrumentId, Long evidenceId, String reason, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        if (principal == null) {
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Authenticated session required");
        }
        FdrInstrumentEntity inst = tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session);
        ReleaseEvidenceEntity entity = evidenceRepo.findByIdAndInstrumentId(evidenceId, inst.getId())
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "Not Found", "Release evidence not found"));

        entity.setVerificationStatus(ReleaseEvidenceStatus.REVOKED);
        entity.setRevokedByUserId(principal.userId());
        entity.setRevokedAt(Instant.now());
        entity.setRevocationReason(reason);
        entity = evidenceRepo.save(entity);

        ledgerService.append(inst.getId(), "BANK_EVIDENCE_REVOKED", Map.of(
                "evidenceId", entity.getId(),
                "revokedByUserId", principal.userId(),
                "reason", reason != null ? reason : ""
        ));
        auditService.recordSecurityEvent(
                principal.userId(), "BANK_EVIDENCE_REVOKED", "WARN", "RELEASE_EVIDENCE", String.valueOf(entity.getId()),
                Map.of("instrumentId", inst.getId())
        );

        return toView(entity);
    }

    @PreAuthorize("@authz.hasPermission('FDR_READ')")
    @Transactional(readOnly = true)
    public List<ReleaseEvidenceView> listForInstrument(Long instrumentId, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        FdrInstrumentEntity inst = principal != null
                ? tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session)
                : instrumentRepo.findById(instrumentId)
                        .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "Not Found", "Instrument not found"));
        return evidenceRepo.findByInstrumentIdOrderByIdDesc(inst.getId()).stream()
                .map(this::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean hasValidVerifiedEvidence(Long instrumentId, Long institutionPkId) {
        Instant now = Instant.now();
        return evidenceRepo.findByInstrumentIdOrderByIdDesc(instrumentId).stream()
                .anyMatch(ev -> ev.getInstitutionPkId().equals(institutionPkId)
                        && ev.getVerificationStatus() == ReleaseEvidenceStatus.VERIFIED
                        && ev.getRevokedAt() == null
                        && (ev.getExpiresAt() == null || ev.getExpiresAt().isAfter(now))
                        && isVerifierActiveIfPresent(ev.getBankVerifierId(), now));
    }

    private boolean isVerifierActiveIfPresent(Long bankVerifierId, Instant now) {
        if (bankVerifierId == null) {
            return true;
        }
        return bankVerifierRepo.findById(bankVerifierId)
                .map(v -> v.getStatus() != BankVerifierStatus.REVOKED
                        && v.getRevokedAt() == null
                        && !v.getValidFrom().isAfter(now)
                        && (v.getValidUntil() == null || v.getValidUntil().isAfter(now)))
                .orElse(false);
    }

    private ReleaseEvidenceView toView(ReleaseEvidenceEntity e) {
        return new ReleaseEvidenceView(
                e.getId(),
                e.getInstrumentId(),
                e.getInstitutionPkId(),
                e.getKeyId(),
                e.getEvidenceType(),
                e.getVerificationStatus(),
                e.getVerifiedByPrincipal(),
                e.getVerifiedAt(),
                e.getPayloadDigest(),
                e.getNotes(),
                e.getRevokedAt(),
                e.getRevocationReason(),
                e.getExpiresAt(),
                e.getCreatedAt()
        );
    }
}
