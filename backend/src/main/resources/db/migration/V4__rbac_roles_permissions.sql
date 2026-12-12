CREATE TABLE roles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NOT NULL,
    CONSTRAINT uq_roles_name UNIQUE (name)
);

CREATE TABLE permissions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    description VARCHAR(255) NOT NULL,
    CONSTRAINT uq_permissions_code UNIQUE (code)
);

CREATE TABLE role_permissions (
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, permission_id),
    CONSTRAINT fk_rp_role FOREIGN KEY (role_id) REFERENCES roles(id),
    CONSTRAINT fk_rp_permission FOREIGN KEY (permission_id) REFERENCES permissions(id)
);

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    assigned_by BIGINT NULL,
    assigned_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    revoked_at TIMESTAMP(6) NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_ur_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_ur_role FOREIGN KEY (role_id) REFERENCES roles(id),
    CONSTRAINT fk_ur_assigned_by FOREIGN KEY (assigned_by) REFERENCES users(id)
);

INSERT INTO roles (name, description) VALUES
    ('SUPER_ADMIN', 'Platform bootstrap and institution provisioning administrator'),
    ('SECURITY_ADMIN', 'Security policy, MFA enforcement, and security event administrator'),
    ('INSTITUTION_ADMIN', 'Institution-scoped user and role administrator'),
    ('INSTITUTION_USER', 'Institution treasury operator submitting FDR claims and release requests'),
    ('BANK_VERIFIER', 'Authenticated bank machine identity submitting signed attestations and release evidence'),
    ('REGULATOR_REVIEWER', 'Independent regulatory reviewer for discrepancies and release eligibility'),
    ('REGULATOR_APPROVER', 'Independent regulatory approver for final release decisions'),
    ('AUDITOR', 'Read-only auditor for instruments, history, and ledger verification');

INSERT INTO permissions (code, description) VALUES
    ('USER_READ', 'Read user accounts'),
    ('USER_CREATE', 'Create or invite user accounts'),
    ('USER_UPDATE', 'Update user profile details'),
    ('USER_DISABLE', 'Disable user accounts'),
    ('ROLE_ASSIGN', 'Assign roles within authorized scope'),
    ('INSTITUTION_READ', 'Read institution records'),
    ('INSTITUTION_MANAGE', 'Create and manage institutions'),
    ('FDR_CREATE', 'Register new FDR instruments'),
    ('FDR_READ', 'Read FDR instruments and claims'),
    ('FDR_UPDATE_CLAIM', 'Submit or revise FDR claims'),
    ('FDR_SUBMIT', 'Upload supporting documents for FDR claims'),
    ('FDR_VIEW_ATTESTATION', 'View independent bank attestations'),
    ('BANK_ATTESTATION_SUBMIT', 'Submit signed bank attestations and release evidence'),
    ('DISCREPANCY_READ', 'Read field-level discrepancies'),
    ('DISCREPANCY_REVIEW', 'Review and annotate discrepancies'),
    ('RELEASE_REQUEST', 'Request release of an FDR instrument'),
    ('RELEASE_REVIEW', 'Perform independent regulatory release review'),
    ('RELEASE_APPROVE', 'Approve or reject release after gates pass'),
    ('LEDGER_READ', 'Read decision ledger entries'),
    ('LEDGER_VERIFY', 'Verify decision ledger SHA-256 hash chain'),
    ('AUDIT_READ', 'Read audit trails and export authorized reports'),
    ('SECURITY_EVENT_READ', 'Read security and authentication events'),
    ('SYSTEM_CONFIG_MANAGE', 'Manage system security configuration');

-- SUPER_ADMIN
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'SUPER_ADMIN' AND p.code IN (
    'USER_READ', 'USER_CREATE', 'USER_UPDATE', 'USER_DISABLE', 'ROLE_ASSIGN',
    'INSTITUTION_READ', 'INSTITUTION_MANAGE', 'AUDIT_READ', 'SECURITY_EVENT_READ', 'SYSTEM_CONFIG_MANAGE'
);

-- SECURITY_ADMIN
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'SECURITY_ADMIN' AND p.code IN (
    'USER_READ', 'USER_DISABLE', 'INSTITUTION_READ',
    'LEDGER_VERIFY', 'AUDIT_READ', 'SECURITY_EVENT_READ', 'SYSTEM_CONFIG_MANAGE'
);

-- INSTITUTION_ADMIN (institution-scoped)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'INSTITUTION_ADMIN' AND p.code IN (
    'USER_READ', 'USER_CREATE', 'USER_UPDATE', 'USER_DISABLE', 'ROLE_ASSIGN',
    'INSTITUTION_READ', 'FDR_READ', 'FDR_VIEW_ATTESTATION', 'DISCREPANCY_READ'
);

-- INSTITUTION_USER (institution-scoped)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'INSTITUTION_USER' AND p.code IN (
    'INSTITUTION_READ', 'FDR_CREATE', 'FDR_READ', 'FDR_UPDATE_CLAIM', 'FDR_SUBMIT',
    'FDR_VIEW_ATTESTATION', 'DISCREPANCY_READ', 'RELEASE_REQUEST'
);

-- BANK_VERIFIER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'BANK_VERIFIER' AND p.code IN (
    'FDR_READ', 'FDR_VIEW_ATTESTATION', 'BANK_ATTESTATION_SUBMIT'
);

-- REGULATOR_REVIEWER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'REGULATOR_REVIEWER' AND p.code IN (
    'INSTITUTION_READ', 'FDR_READ', 'FDR_VIEW_ATTESTATION',
    'DISCREPANCY_READ', 'DISCREPANCY_REVIEW', 'RELEASE_REVIEW', 'LEDGER_READ', 'LEDGER_VERIFY'
);

-- REGULATOR_APPROVER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'REGULATOR_APPROVER' AND p.code IN (
    'INSTITUTION_READ', 'FDR_READ', 'FDR_VIEW_ATTESTATION',
    'DISCREPANCY_READ', 'RELEASE_APPROVE', 'LEDGER_READ', 'LEDGER_VERIFY'
);

-- AUDITOR
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.name = 'AUDITOR' AND p.code IN (
    'INSTITUTION_READ', 'FDR_READ', 'FDR_VIEW_ATTESTATION',
    'DISCREPANCY_READ', 'LEDGER_READ', 'LEDGER_VERIFY', 'AUDIT_READ', 'SECURITY_EVENT_READ'
);
