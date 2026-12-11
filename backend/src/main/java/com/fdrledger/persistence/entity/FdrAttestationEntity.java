package com.fdrledger.persistence.entity;

import com.fdrledger.domain.model.AttestedStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "fdr_attestations")
public class FdrAttestationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_id", nullable = false)
    private Long instrumentId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "as_of_ts", nullable = false)
    private Instant asOfTs;

    @Column(name = "bank_code", nullable = false, length = 64)
    private String bankCode;

    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "maturity_date", nullable = false)
    private LocalDate maturityDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "attested_status", nullable = false, length = 32)
    private AttestedStatus attestedStatus;

    @Column(name = "payload_digest", nullable = false, length = 64)
    private String payloadDigest;

    @Column(name = "stored_outcome_json", nullable = false, columnDefinition = "TEXT")
    private String storedOutcomeJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getInstrumentId() { return instrumentId; }
    public void setInstrumentId(Long instrumentId) { this.instrumentId = instrumentId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Instant getAsOfTs() { return asOfTs; }
    public void setAsOfTs(Instant asOfTs) { this.asOfTs = asOfTs; }
    public String getBankCode() { return bankCode; }
    public void setBankCode(String bankCode) { this.bankCode = bankCode; }
    public Long getAmountPaise() { return amountPaise; }
    public void setAmountPaise(Long amountPaise) { this.amountPaise = amountPaise; }
    public LocalDate getIssueDate() { return issueDate; }
    public void setIssueDate(LocalDate issueDate) { this.issueDate = issueDate; }
    public LocalDate getMaturityDate() { return maturityDate; }
    public void setMaturityDate(LocalDate maturityDate) { this.maturityDate = maturityDate; }
    public AttestedStatus getAttestedStatus() { return attestedStatus; }
    public void setAttestedStatus(AttestedStatus attestedStatus) { this.attestedStatus = attestedStatus; }
    public String getPayloadDigest() { return payloadDigest; }
    public void setPayloadDigest(String payloadDigest) { this.payloadDigest = payloadDigest; }
    public String getStoredOutcomeJson() { return storedOutcomeJson; }
    public void setStoredOutcomeJson(String storedOutcomeJson) { this.storedOutcomeJson = storedOutcomeJson; }
    public Instant getCreatedAt() { return createdAt; }
}
