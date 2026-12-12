-- Phase 5 (Stage 5A & 5B): Independent Bank Verifier Identities and Release Evidence

CREATE TABLE bank_verifiers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    bank_code VARCHAR(64) NOT NULL,
    key_id VARCHAR(64) NOT NULL,
    hmac_secret_ciphertext VARCHAR(512) NOT NULL,
    status VARCHAR(16) NOT NULL,
    valid_from TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    valid_until TIMESTAMP(6) NULL,
    created_by BIGINT NULL,
    revoked_by BIGINT NULL,
    revoked_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uq_bv_key_id UNIQUE (key_id),
    CONSTRAINT fk_bv_created_by FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT fk_bv_revoked_by FOREIGN KEY (revoked_by) REFERENCES users(id)
);

CREATE INDEX idx_bv_bank_status ON bank_verifiers (bank_code, status);

CREATE TABLE release_evidence (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instrument_id BIGINT NOT NULL,
    institution_pk_id BIGINT NOT NULL,
    bank_verifier_id BIGINT NULL,
    key_id VARCHAR(64) NULL,
    evidence_type VARCHAR(64) NOT NULL,
    verification_status VARCHAR(32) NOT NULL,
    verified_by_principal VARCHAR(128) NOT NULL,
    verified_by_user_id BIGINT NULL,
    verified_at TIMESTAMP(6) NULL,
    payload_digest VARCHAR(64) NOT NULL,
    notes VARCHAR(500) NULL,
    revoked_by_user_id BIGINT NULL,
    revoked_at TIMESTAMP(6) NULL,
    revocation_reason VARCHAR(500) NULL,
    expires_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_re_instrument FOREIGN KEY (instrument_id) REFERENCES fdr_instruments(id),
    CONSTRAINT fk_re_institution FOREIGN KEY (institution_pk_id) REFERENCES institutions(id),
    CONSTRAINT fk_re_bank_verifier FOREIGN KEY (bank_verifier_id) REFERENCES bank_verifiers(id),
    CONSTRAINT fk_re_verified_user FOREIGN KEY (verified_by_user_id) REFERENCES users(id),
    CONSTRAINT fk_re_revoked_user FOREIGN KEY (revoked_by_user_id) REFERENCES users(id)
);

CREATE INDEX idx_re_inst_status ON release_evidence (instrument_id, verification_status);
CREATE INDEX idx_re_institution ON release_evidence (institution_pk_id);
