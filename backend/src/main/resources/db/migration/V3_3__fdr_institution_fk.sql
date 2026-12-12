ALTER TABLE fdr_instruments
    MODIFY COLUMN institution_pk_id BIGINT NOT NULL;

ALTER TABLE fdr_instruments
    ADD CONSTRAINT fk_fdr_instrument_institution
        FOREIGN KEY (institution_pk_id) REFERENCES institutions(id);

CREATE INDEX idx_fdr_instruments_institution_pk ON fdr_instruments (institution_pk_id);
