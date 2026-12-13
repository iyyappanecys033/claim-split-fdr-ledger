# Role-Permission Test Matrix

| Role | Auth | MFA | Dashboard | Accessible Routes | Denied Routes | Live API Verification | Result |
|---|---|---|---|---|---|---|---|
| `INSTITUTION_USER` | `200` | N/A | Institutional Operator | `/dashboard`, `/fdrs`, `/fdrs/:id`, `/discrepancies`, `/profile` | `/attestations`, `/governance/*`, `/ledger`, `/admin/*` | `GET /api/fdrs` `200`; `/api/ledger` `403`; `release-decision` `403` | **PASS** |
| `BANK_VERIFIER` | `200` | N/A | Bank Verifier | `/dashboard`, `/fdrs`, `/fdrs/:id`, `/attestations`, `/governance/evidence`, `/profile` | `/discrepancies`, `/governance/reviews`, `/governance/approvals`, `/ledger`, `/admin/*` | `GET /api/fdrs` `200`; `/api/ledger/verify` `403`; `release-decision` `403` | **PASS** |
| `REGULATOR_REVIEWER` | `200` | N/A | Regulator Reviewer | `/dashboard`, `/fdrs`, `/fdrs/:id`, `/discrepancies`, `/governance/reviews`, `/ledger`, `/profile` | `/attestations`, `/governance/evidence`, `/governance/approvals`, `/admin/*` | `GET /api/ledger/verify` `200`; `release-review` `409` (gated); `release-decision` `403` | **PASS** |
| `AUDITOR` | `200` | N/A | Independent Auditor | `/dashboard`, `/fdrs`, `/fdrs/:id`, `/discrepancies`, `/ledger`, `/admin/verifiers`, `/profile` | `/attestations`, `/governance/*`, `/admin/users` | `GET /api/ledger/verify` `200`; `GET /api/bank-verifiers` `200`; all mutations `403` | **PASS** |
| `REGULATOR_APPROVER` | `200` (`PRE_MFA_SETUP`) | Required | Halted at MFA Enrollment | `/mfa/enroll` UI only | All workspace routes gated | `GET /api/fdrs` `403` in `PRE_MFA_SETUP` | **BLOCKED (Post-MFA)** |
| `SUPER_ADMIN` | `200` (`PRE_MFA_SETUP`) | Required | Halted at MFA Enrollment | `/mfa/enroll` UI only | All workspace routes gated | `GET /api/bank-verifiers` `403` in `PRE_MFA_SETUP` | **BLOCKED (Post-MFA)** |
| `INSTITUTION_ADMIN` | N/A | N/A | N/A | N/A | N/A | No seeded account in `V10__seed_rbac_users.sql` | **BLOCKED (Fixture)** |
| `SECURITY_ADMIN` | N/A | N/A | N/A | N/A | N/A | No seeded account in `V10__seed_rbac_users.sql` | **BLOCKED (Fixture)** |
