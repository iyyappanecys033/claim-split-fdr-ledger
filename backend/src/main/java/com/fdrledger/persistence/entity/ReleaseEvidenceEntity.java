package com.fdrledger.persistence.entity;

import com.fdrledger.domain.model.ReleaseEvidenceStatus;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "release_evidence")
public class ReleaseEvidenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_id", nullable = false)
    private Long instrumentId;

    @Column(name = "institution_pk_id", nullable = false)
    private Long institutionPkId;

    @Column(name = "bank_verifier_id")
    private Long bankVerifierId;

    @Column(name = "key_id", length = 64)
    private String keyId;

    @Column(name = "evidence_type", nullable = false, length = 64)
    private String evidenceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 32)
    private ReleaseEvidenceStatus verificationStatus;

    @Column(name = "verified_by_principal", nullable = false, length = 128)
    private String verifiedByPrincipal;

    @Column(name = "verified_by_user_id")
    private Long verifiedByUserId;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "payload_digest", nullable = false, length = 64)
    private String payloadDigest;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "revoked_by_user_id")
    private Long revokedByUserId;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revocation_reason", length = 500)
    private String revocationReason;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "idempotency_key", length = 128, unique = true)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getInstrumentId() { return instrumentId; }
    public void setInstrumentId(Long instrumentId) { this.instrumentId = instrumentId; }
    public Long getInstitutionPkId() { return institutionPkId; }
    public void setInstitutionPkId(Long institutionPkId) { this.institutionPkId = institutionPkId; }
    public Long getBankVerifierId() { return bankVerifierId; }
    public void setBankVerifierId(Long bankVerifierId) { this.bankVerifierId = bankVerifierId; }
    public String getKeyId() { return keyId; }
    public void setKeyId(String keyId) { this.keyId = keyId; }
    public String getEvidenceType() { return evidenceType; }
    public void setEvidenceType(String evidenceType) { this.evidenceType = evidenceType; }
    public ReleaseEvidenceStatus getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(ReleaseEvidenceStatus verificationStatus) { this.verificationStatus = verificationStatus; }
    public String getVerifiedByPrincipal() { return verifiedByPrincipal; }
    public void setVerifiedByPrincipal(String verifiedByPrincipal) { this.verifiedByPrincipal = verifiedByPrincipal; }
    public Long getVerifiedByUserId() { return verifiedByUserId; }
    public void setVerifiedByUserId(Long verifiedByUserId) { this.verifiedByUserId = verifiedByUserId; }
    public Instant getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }
    public String getPayloadDigest() { return payloadDigest; }
    public void setPayloadDigest(String payloadDigest) { this.payloadDigest = payloadDigest; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Long getRevokedByUserId() { return revokedByUserId; }
    public void setRevokedByUserId(Long revokedByUserId) { this.revokedByUserId = revokedByUserId; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
    public String getRevocationReason() { return revocationReason; }
    public void setRevocationReason(String revocationReason) { this.revocationReason = revocationReason; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Instant getCreatedAt() { return createdAt; }
}
