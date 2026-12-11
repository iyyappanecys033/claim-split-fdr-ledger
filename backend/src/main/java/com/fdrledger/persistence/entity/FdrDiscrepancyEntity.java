package com.fdrledger.persistence.entity;

import com.fdrledger.domain.model.DiscrepancyCode;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "fdr_discrepancies")
public class FdrDiscrepancyEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_id", nullable = false)
    private Long instrumentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "code", nullable = false, length = 64)
    private DiscrepancyCode code;

    @Column(name = "claimed_val", length = 255)
    private String claimedVal;

    @Column(name = "attested_val", length = 255)
    private String attestedVal;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getInstrumentId() { return instrumentId; }
    public void setInstrumentId(Long instrumentId) { this.instrumentId = instrumentId; }
    public DiscrepancyCode getCode() { return code; }
    public void setCode(DiscrepancyCode code) { this.code = code; }
    public String getClaimedVal() { return claimedVal; }
    public void setClaimedVal(String claimedVal) { this.claimedVal = claimedVal; }
    public String getAttestedVal() { return attestedVal; }
    public void setAttestedVal(String attestedVal) { this.attestedVal = attestedVal; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
}
