-- Phase 5 Hardening: Atomic database-backed idempotency key for machine bank release evidence

ALTER TABLE release_evidence
    ADD COLUMN idempotency_key VARCHAR(128) NULL;

ALTER TABLE release_evidence
    ADD CONSTRAINT uq_re_idempotency_key UNIQUE (idempotency_key);
