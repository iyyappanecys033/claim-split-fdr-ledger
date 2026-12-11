CREATE TABLE fdr_instruments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institution_id VARCHAR(64) NOT NULL,
    fdr_ref_no VARCHAR(128) NOT NULL,
    lifecycle_state VARCHAR(32) NOT NULL,
    extraction_status VARCHAR(32) NOT NULL DEFAULT 'NONE',
    document_storage_key VARCHAR(128) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uq_fdr_institution_ref UNIQUE (institution_id, fdr_ref_no)
);

CREATE TABLE fdr_claims (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    claim_version INT NOT NULL,
    fdr_ref_no VARCHAR(128) NULL,
    bank_code VARCHAR(64) NOT NULL,
    amount_paise BIGINT NOT NULL,
    issue_date DATE NULL,
    maturity_date DATE NOT NULL,
    source VARCHAR(32) NOT NULL,
    confidence_json TEXT NULL,
    needs_review BOOLEAN NOT NULL DEFAULT FALSE,
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uq_claim_instrument_version UNIQUE (instrument_id, claim_version),
    CONSTRAINT fk_claims_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id)
);

CREATE TABLE fdr_attestations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    as_of_ts TIMESTAMP(6) NOT NULL,
    bank_code VARCHAR(64) NOT NULL,
    amount_paise BIGINT NOT NULL,
    issue_date DATE NULL,
    maturity_date DATE NOT NULL,
    attested_status VARCHAR(32) NOT NULL,
    payload_digest VARCHAR(64) NOT NULL,
    stored_outcome_json TEXT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uq_attestation_idempotency UNIQUE (idempotency_key),
    CONSTRAINT fk_attestations_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id)
);

CREATE INDEX idx_attestations_instrument_asof ON fdr_attestations (instrument_id, as_of_ts DESC);

CREATE TABLE fdr_discrepancies (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    code VARCHAR(64) NOT NULL,
    claimed_val VARCHAR(255) NULL,
    attested_val VARCHAR(255) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    resolved_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_discrepancies_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id)
);

CREATE INDEX idx_discrepancies_instrument_open ON fdr_discrepancies (instrument_id, resolved_at);

CREATE TABLE release_approvals (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    approver_id VARCHAR(64) NOT NULL,
    decision VARCHAR(32) NOT NULL,
    reason VARCHAR(512) NULL,
    decided_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_release_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id)
);

CREATE INDEX idx_release_instrument ON release_approvals (instrument_id, decided_at DESC);

CREATE TABLE deadline_alerts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    rule_code VARCHAR(64) NOT NULL,
    attested_maturity_date DATE NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uq_alert_instrument_rule_date UNIQUE (instrument_id, rule_code, attested_maturity_date),
    CONSTRAINT fk_alerts_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id)
);

CREATE TABLE decision_ledger (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload_json TEXT NOT NULL,
    prev_hash VARCHAR(64) NOT NULL,
    entry_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_ledger_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id)
);

CREATE INDEX idx_ledger_instrument ON decision_ledger (instrument_id);
