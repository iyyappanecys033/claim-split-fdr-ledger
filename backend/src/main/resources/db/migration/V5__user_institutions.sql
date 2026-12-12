CREATE TABLE user_institutions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    institution_id BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    assigned_by BIGINT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    revoked_at TIMESTAMP(6) NULL,
    CONSTRAINT uq_user_institution UNIQUE (user_id, institution_id),
    CONSTRAINT fk_ui_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_ui_institution FOREIGN KEY (institution_id) REFERENCES institutions(id),
    CONSTRAINT fk_ui_assigned_by FOREIGN KEY (assigned_by) REFERENCES users(id)
);

CREATE INDEX idx_ui_institution_status ON user_institutions (institution_id, status);
CREATE INDEX idx_ui_user_status ON user_institutions (user_id, status);
