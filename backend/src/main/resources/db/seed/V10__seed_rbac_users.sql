-- Local MySQL RBAC seed data (loaded only when spring.profiles.active=local)
-- Password for all seeded accounts: FdrLedger@2026 (Argon2id)

INSERT IGNORE INTO institutions (code, name, status)
VALUES ('INST-001', 'National Capital Institute', 'ACTIVE');

INSERT IGNORE INTO users (email, password_hash, full_name, status, mfa_enabled)
VALUES
    ('institution@fdr.local', '$argon2id$v=19$m=16384,t=2,p=1$mtD8AbxKlURXG+V/lb1mcg$vkzi3AZzcUy77x/vyfc+Y/CIturgVsNKySZ2KHnvx3w', 'Institution Operator', 'ACTIVE', FALSE),
    ('reviewer@fdr.local', '$argon2id$v=19$m=16384,t=2,p=1$mtD8AbxKlURXG+V/lb1mcg$vkzi3AZzcUy77x/vyfc+Y/CIturgVsNKySZ2KHnvx3w', 'Regulatory Reviewer', 'ACTIVE', FALSE),
    ('approver@fdr.local', '$argon2id$v=19$m=16384,t=2,p=1$mtD8AbxKlURXG+V/lb1mcg$vkzi3AZzcUy77x/vyfc+Y/CIturgVsNKySZ2KHnvx3w', 'Regulatory Approver', 'ACTIVE', FALSE),
    ('bank@fdr.local', '$argon2id$v=19$m=16384,t=2,p=1$mtD8AbxKlURXG+V/lb1mcg$vkzi3AZzcUy77x/vyfc+Y/CIturgVsNKySZ2KHnvx3w', 'Bank Verifier Officer', 'ACTIVE', FALSE),
    ('auditor@fdr.local', '$argon2id$v=19$m=16384,t=2,p=1$mtD8AbxKlURXG+V/lb1mcg$vkzi3AZzcUy77x/vyfc+Y/CIturgVsNKySZ2KHnvx3w', 'Compliance Auditor', 'ACTIVE', FALSE),
    ('admin@fdr.local', '$argon2id$v=19$m=16384,t=2,p=1$mtD8AbxKlURXG+V/lb1mcg$vkzi3AZzcUy77x/vyfc+Y/CIturgVsNKySZ2KHnvx3w', 'Platform Super Admin', 'ACTIVE', FALSE);

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.name = 'INSTITUTION_USER' WHERE u.email = 'institution@fdr.local';

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.name = 'REGULATOR_REVIEWER' WHERE u.email = 'reviewer@fdr.local';

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.name = 'REGULATOR_APPROVER' WHERE u.email = 'approver@fdr.local';

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.name = 'BANK_VERIFIER' WHERE u.email = 'bank@fdr.local';

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.name = 'AUDITOR' WHERE u.email = 'auditor@fdr.local';

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.name = 'SUPER_ADMIN' WHERE u.email = 'admin@fdr.local';

INSERT IGNORE INTO user_institutions (user_id, institution_id, status, is_primary)
SELECT u.id, i.id, 'ACTIVE', TRUE
FROM users u
JOIN institutions i ON i.code = 'INST-001'
WHERE u.email IN ('institution@fdr.local', 'bank@fdr.local');
