-- Phase 5 (Stage 5C & 5D): Three-Person Release Governance & Separation of Duties

CREATE TABLE release_governance_cases (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    institution_pk_id BIGINT NOT NULL,
    requester_user_id BIGINT NOT NULL,
    request_reason VARCHAR(500) NULL,
    requested_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    reviewer_user_id BIGINT NULL,
    review_decision VARCHAR(32) NULL,
    review_reason VARCHAR(500) NULL,
    reviewed_at TIMESTAMP(6) NULL,
    approver_user_id BIGINT NULL,
    approval_decision VARCHAR(32) NULL,
    approval_reason VARCHAR(500) NULL,
    decided_at TIMESTAMP(6) NULL,
    status VARCHAR(32) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_rgc_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id),
    CONSTRAINT fk_rgc_institution FOREIGN KEY (institution_pk_id) REFERENCES institutions(id),
    CONSTRAINT fk_rgc_requester FOREIGN KEY (requester_user_id) REFERENCES users(id),
    CONSTRAINT fk_rgc_reviewer FOREIGN KEY (reviewer_user_id) REFERENCES users(id),
    CONSTRAINT fk_rgc_approver FOREIGN KEY (approver_user_id) REFERENCES users(id)
);

CREATE INDEX idx_rgc_inst_status ON release_governance_cases (instrument_id, status);
CREATE INDEX idx_rgc_institution ON release_governance_cases (institution_pk_id);
