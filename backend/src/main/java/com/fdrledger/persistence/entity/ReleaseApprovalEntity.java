package com.fdrledger.persistence.entity;

import com.fdrledger.domain.model.ReleaseDecisionType;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "release_approvals")
public class ReleaseApprovalEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_id", nullable = false)
    private Long instrumentId;

    @Column(name = "approver_id", nullable = false, length = 64)
    private String approverId;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 32)
    private ReleaseDecisionType decision;

    @Column(name = "reason", length = 512)
    private String reason;

    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;

    @PrePersist
    void onCreate() {
        this.decidedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getInstrumentId() { return instrumentId; }
    public void setInstrumentId(Long instrumentId) { this.instrumentId = instrumentId; }
    public String getApproverId() { return approverId; }
    public void setApproverId(String approverId) { this.approverId = approverId; }
    public ReleaseDecisionType getDecision() { return decision; }
    public void setDecision(ReleaseDecisionType decision) { this.decision = decision; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Instant getDecidedAt() { return decidedAt; }
}
