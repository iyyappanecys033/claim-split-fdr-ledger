package com.fdrledger.persistence.entity;

import com.fdrledger.domain.model.ReleaseDecisionType;
import com.fdrledger.domain.model.ReleaseGovernanceStatus;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "release_governance_cases")
public class ReleaseGovernanceCaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_id", nullable = false)
    private Long instrumentId;

    @Column(name = "institution_pk_id", nullable = false)
    private Long institutionPkId;

    @Column(name = "requester_user_id", nullable = false)
    private Long requesterUserId;

    @Column(name = "request_reason", length = 500)
    private String requestReason;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "reviewer_user_id")
    private Long reviewerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_decision", length = 32)
    private ReleaseDecisionType reviewDecision;

    @Column(name = "review_reason", length = 500)
    private String reviewReason;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "approver_user_id")
    private Long approverUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_decision", length = 32)
    private ReleaseDecisionType approvalDecision;

    @Column(name = "approval_reason", length = 500)
    private String approvalReason;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ReleaseGovernanceStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @PrePersist
    void onCreate() {
        if (this.requestedAt == null) {
            this.requestedAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public Long getInstrumentId() { return instrumentId; }
    public void setInstrumentId(Long instrumentId) { this.instrumentId = instrumentId; }
    public Long getInstitutionPkId() { return institutionPkId; }
    public void setInstitutionPkId(Long institutionPkId) { this.institutionPkId = institutionPkId; }
    public Long getRequesterUserId() { return requesterUserId; }
    public void setRequesterUserId(Long requesterUserId) { this.requesterUserId = requesterUserId; }
    public String getRequestReason() { return requestReason; }
    public void setRequestReason(String requestReason) { this.requestReason = requestReason; }
    public Instant getRequestedAt() { return requestedAt; }
    public Long getReviewerUserId() { return reviewerUserId; }
    public void setReviewerUserId(Long reviewerUserId) { this.reviewerUserId = reviewerUserId; }
    public ReleaseDecisionType getReviewDecision() { return reviewDecision; }
    public void setReviewDecision(ReleaseDecisionType reviewDecision) { this.reviewDecision = reviewDecision; }
    public String getReviewReason() { return reviewReason; }
    public void setReviewReason(String reviewReason) { this.reviewReason = reviewReason; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Long getApproverUserId() { return approverUserId; }
    public void setApproverUserId(Long approverUserId) { this.approverUserId = approverUserId; }
    public ReleaseDecisionType getApprovalDecision() { return approvalDecision; }
    public void setApprovalDecision(ReleaseDecisionType approvalDecision) { this.approvalDecision = approvalDecision; }
    public String getApprovalReason() { return approvalReason; }
    public void setApprovalReason(String approvalReason) { this.approvalReason = approvalReason; }
    public Instant getDecidedAt() { return decidedAt; }
    public void setDecidedAt(Instant decidedAt) { this.decidedAt = decidedAt; }
    public ReleaseGovernanceStatus getStatus() { return status; }
    public void setStatus(ReleaseGovernanceStatus status) { this.status = status; }
    public Long getVersion() { return version; }
}
