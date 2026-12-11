package com.fdrledger.persistence.entity;

import com.fdrledger.domain.model.ClaimSource;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "fdr_claims")
public class FdrClaimEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_id", nullable = false)
    private Long instrumentId;

    @Column(name = "claim_version", nullable = false)
    private Integer claimVersion;

    @Column(name = "fdr_ref_no", length = 128)
    private String fdrRefNo;

    @Column(name = "bank_code", nullable = false, length = 64)
    private String bankCode;

    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "maturity_date", nullable = false)
    private LocalDate maturityDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 32)
    private ClaimSource source;

    @Column(name = "confidence_json", columnDefinition = "TEXT")
    private String confidenceJson;

    @Column(name = "needs_review", nullable = false)
    private boolean needsReview;

    @Column(name = "created_by", nullable = false, length = 64)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getInstrumentId() { return instrumentId; }
    public void setInstrumentId(Long instrumentId) { this.instrumentId = instrumentId; }
    public Integer getClaimVersion() { return claimVersion; }
    public void setClaimVersion(Integer claimVersion) { this.claimVersion = claimVersion; }
    public String getFdrRefNo() { return fdrRefNo; }
    public void setFdrRefNo(String fdrRefNo) { this.fdrRefNo = fdrRefNo; }
    public String getBankCode() { return bankCode; }
    public void setBankCode(String bankCode) { this.bankCode = bankCode; }
    public Long getAmountPaise() { return amountPaise; }
    public void setAmountPaise(Long amountPaise) { this.amountPaise = amountPaise; }
    public LocalDate getIssueDate() { return issueDate; }
    public void setIssueDate(LocalDate issueDate) { this.issueDate = issueDate; }
    public LocalDate getMaturityDate() { return maturityDate; }
    public void setMaturityDate(LocalDate maturityDate) { this.maturityDate = maturityDate; }
    public ClaimSource getSource() { return source; }
    public void setSource(ClaimSource source) { this.source = source; }
    public String getConfidenceJson() { return confidenceJson; }
    public void setConfidenceJson(String confidenceJson) { this.confidenceJson = confidenceJson; }
    public boolean isNeedsReview() { return needsReview; }
    public void setNeedsReview(boolean needsReview) { this.needsReview = needsReview; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
