package com.fdrledger.service;

import com.fdrledger.domain.model.BankVerifierStatus;
import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.persistence.entity.BankVerifierEntity;
import com.fdrledger.persistence.repository.BankVerifierRepository;
import com.fdrledger.security.AesGcmCryptoService;
import com.fdrledger.security.AuthenticatedPrincipal;
import com.fdrledger.security.SecurityAuditService;
import com.fdrledger.security.TenantAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@Service
public class BankVerifierService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public record BankVerifierView(
            Long id,
            String bankCode,
            String keyId,
            BankVerifierStatus status,
            Instant validFrom,
            Instant validUntil,
            Instant revokedAt,
            Instant createdAt
    ) {}

    public record BankVerifierProvisionResult(
            Long id,
            String bankCode,
            String keyId,
            BankVerifierStatus status,
            Instant validFrom,
            Instant validUntil,
            String oneTimeHmacSecret
    ) {}

    private final BankVerifierRepository bankVerifierRepo;
    private final AesGcmCryptoService cryptoService;
    private final CanonicalJsonService canonicalJsonService;
    private final SecurityAuditService auditService;
    private final TenantAccessService tenantAccessService;

    public BankVerifierService(
            BankVerifierRepository bankVerifierRepo,
            AesGcmCryptoService cryptoService,
            CanonicalJsonService canonicalJsonService,
            SecurityAuditService auditService,
            TenantAccessService tenantAccessService
    ) {
        this.bankVerifierRepo = bankVerifierRepo;
        this.cryptoService = cryptoService;
        this.canonicalJsonService = canonicalJsonService;
        this.auditService = auditService;
        this.tenantAccessService = tenantAccessService;
    }

    @PreAuthorize("@authz.hasPermission('SYSTEM_CONFIG_MANAGE')")
    @Transactional
    public BankVerifierProvisionResult provision(
            String bankCode,
            String keyId,
            String providedSecret,
            Instant validFrom,
            Instant validUntil
    ) {
        String normalizedBank = bankCode.strip().toUpperCase();
        String normalizedKeyId = keyId.strip();
        if (bankVerifierRepo.existsByKeyId(normalizedKeyId)) {
            throw new DomainException(HttpStatus.CONFLICT, "Conflict", "Bank verifier keyId already exists");
        }
        String rawSecret = (providedSecret != null && !providedSecret.isBlank())
                ? providedSecret.strip()
                : generateHexSecret();
        if (rawSecret.length() < 32) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Secret", "Bank HMAC secret must be at least 32 characters");
        }
        Instant now = Instant.now();
        Instant effectiveFrom = validFrom != null ? validFrom : now;
        if (validUntil != null && !validUntil.isAfter(effectiveFrom)) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Invalid Window", "validUntil must be after validFrom");
        }

        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        Long actorId = principal != null ? principal.userId() : null;

        BankVerifierEntity entity = new BankVerifierEntity();
        entity.setBankCode(normalizedBank);
        entity.setKeyId(normalizedKeyId);
        entity.setHmacSecretCiphertext(cryptoService.encrypt(rawSecret));
        entity.setStatus(BankVerifierStatus.ACTIVE);
        entity.setValidFrom(effectiveFrom);
        entity.setValidUntil(validUntil);
        entity.setCreatedBy(actorId);
        entity = bankVerifierRepo.save(entity);

        auditService.recordSecurityEvent(
                actorId,
                "BANK_VERIFIER_PROVISIONED",
                "INFO",
                "BANK_VERIFIER",
                entity.getKeyId(),
                Map.of("bankCode", normalizedBank, "status", "ACTIVE")
        );

        return new BankVerifierProvisionResult(
                entity.getId(),
                entity.getBankCode(),
                entity.getKeyId(),
                entity.getStatus(),
                entity.getValidFrom(),
                entity.getValidUntil(),
                rawSecret
        );
    }

    @PreAuthorize("@authz.hasPermission('SYSTEM_CONFIG_MANAGE')")
    @Transactional
    public BankVerifierProvisionResult rotate(String existingKeyId, String newKeyId, Integer overlapHours) {
        BankVerifierEntity current = bankVerifierRepo.findByKeyId(existingKeyId.strip())
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "Not Found", "Bank verifier key not found"));
        if (current.getStatus() == BankVerifierStatus.REVOKED) {
            throw new DomainException(HttpStatus.CONFLICT, "Conflict", "Cannot rotate a revoked bank verifier key");
        }
        String normalizedNewKeyId = newKeyId.strip();
        if (bankVerifierRepo.existsByKeyId(normalizedNewKeyId)) {
            throw new DomainException(HttpStatus.CONFLICT, "Conflict", "New bank verifier keyId already exists");
        }

        Instant now = Instant.now();
        int hours = (overlapHours != null && overlapHours > 0) ? overlapHours : 24;
        current.setStatus(BankVerifierStatus.ROTATING);
        Instant overlapEnd = now.plus(hours, ChronoUnit.HOURS);
        if (current.getValidUntil() == null || overlapEnd.isBefore(current.getValidUntil())) {
            current.setValidUntil(overlapEnd);
        }
        bankVerifierRepo.save(current);

        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        Long actorId = principal != null ? principal.userId() : null;
        String newSecret = generateHexSecret();

        BankVerifierEntity next = new BankVerifierEntity();
        next.setBankCode(current.getBankCode());
        next.setKeyId(normalizedNewKeyId);
        next.setHmacSecretCiphertext(cryptoService.encrypt(newSecret));
        next.setStatus(BankVerifierStatus.ACTIVE);
        next.setValidFrom(now);
        next.setCreatedBy(actorId);
        next = bankVerifierRepo.save(next);

        auditService.recordSecurityEvent(
                actorId,
                "BANK_VERIFIER_ROTATED",
                "INFO",
                "BANK_VERIFIER",
                current.getKeyId(),
                Map.of("bankCode", current.getBankCode(), "newKeyId", next.getKeyId(), "overlapHours", hours)
        );

        return new BankVerifierProvisionResult(
                next.getId(),
                next.getBankCode(),
                next.getKeyId(),
                next.getStatus(),
                next.getValidFrom(),
                next.getValidUntil(),
                newSecret
        );
    }

    @PreAuthorize("@authz.hasPermission('SYSTEM_CONFIG_MANAGE')")
    @Transactional
    public BankVerifierView revoke(String keyId) {
        BankVerifierEntity entity = bankVerifierRepo.findByKeyId(keyId.strip())
                .orElseThrow(() -> new DomainException(HttpStatus.NOT_FOUND, "Not Found", "Bank verifier key not found"));
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        Long actorId = principal != null ? principal.userId() : null;

        entity.setStatus(BankVerifierStatus.REVOKED);
        entity.setRevokedBy(actorId);
        entity.setRevokedAt(Instant.now());
        entity = bankVerifierRepo.save(entity);

        auditService.recordSecurityEvent(
                actorId,
                "BANK_VERIFIER_REVOKED",
                "WARN",
                "BANK_VERIFIER",
                entity.getKeyId(),
                Map.of("bankCode", entity.getBankCode())
        );

        return toView(entity);
    }

    @PreAuthorize("@authz.hasPermission('SYSTEM_CONFIG_MANAGE') or @authz.hasPermission('AUDIT_READ')")
    @Transactional(readOnly = true)
    public List<BankVerifierView> listAll() {
        return bankVerifierRepo.findAllByOrderByIdDesc().stream()
                .map(this::toView)
                .toList();
    }

    /**
     * Authenticates a signed bank request using X-Bank-Key-Id and constant-time HMAC-SHA256.
     * Never trusts bank headers alone; fails closed on revoked, expired, mismatched, or invalid signatures.
     */
    @Transactional(readOnly = true)
    public BankVerifierEntity authenticateSignedPayload(
            String keyId,
            String expectedBankCode,
            String canonicalPayload,
            String providedSignature
    ) {
        if (keyId == null || keyId.isBlank() || providedSignature == null || providedSignature.isBlank()) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", keyId != null ? keyId : "MISSING",
                    Map.of("reason", "MISSING_KEY_OR_SIGNATURE")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Bank key ID and HMAC signature are required");
        }

        BankVerifierEntity verifier = bankVerifierRepo.findByKeyId(keyId.strip())
                .orElseThrow(() -> {
                    auditService.recordSecurityEventInNewTx(
                            null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", keyId.strip(),
                            Map.of("reason", "UNKNOWN_KEY_ID")
                    );
                    return new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Invalid bank verifier key");
                });

        Instant now = Instant.now();
        if (verifier.getStatus() == BankVerifierStatus.REVOKED || verifier.getRevokedAt() != null) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", verifier.getKeyId(),
                    Map.of("reason", "KEY_REVOKED")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Bank verifier key is revoked");
        }

        if (verifier.getValidFrom().isAfter(now)
                || (verifier.getValidUntil() != null && !verifier.getValidUntil().isAfter(now))) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", verifier.getKeyId(),
                    Map.of("reason", "KEY_OUTSIDE_VALIDITY_WINDOW")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Bank verifier key is expired or not yet valid");
        }

        if (expectedBankCode != null && !verifier.getBankCode().equalsIgnoreCase(expectedBankCode.strip())) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", verifier.getKeyId(),
                    Map.of("reason", "BANK_CODE_MISMATCH")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Bank code does not match verifier identity");
        }

        String decryptedSecret = cryptoService.decrypt(verifier.getHmacSecretCiphertext());
        if (!canonicalJsonService.verifyHmacSha256(decryptedSecret, canonicalPayload, providedSignature)) {
            auditService.recordSecurityEventInNewTx(
                    null, "BANK_AUTH_FAILED", "WARN", "BANK_VERIFIER", verifier.getKeyId(),
                    Map.of("reason", "INVALID_SIGNATURE")
            );
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "Invalid bank attestation HMAC signature");
        }

        return verifier;
    }

    private BankVerifierView toView(BankVerifierEntity e) {
        return new BankVerifierView(
                e.getId(),
                e.getBankCode(),
                e.getKeyId(),
                e.getStatus(),
                e.getValidFrom(),
                e.getValidUntil(),
                e.getRevokedAt(),
                e.getCreatedAt()
        );
    }

    private static String generateHexSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
