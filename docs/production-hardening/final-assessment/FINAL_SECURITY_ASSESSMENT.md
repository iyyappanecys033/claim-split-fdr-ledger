# Final Security Assessment (PRA-02)

- **Date:** 2026-12-13
- **Branch:** `feature/sprint-18-edge-security`

## 1. Core Security & Trust Boundaries Verified
- **Claim-vs-Attestation Separation:** `fdr_claims` and `fdr_attestations` remain strictly separated; extractor drafts never mutate attested state or lifecycle state.
- **Authentication & MFA:** Argon2id passwords, Spring Session JDBC (`HttpOnly` `SESSION` cookie), CSRF (`X-XSRF-TOKEN`), `PRE_MFA_SETUP` enforcement (`403` on business endpoints until TOTP verified), RFC 6238 TOTP + hashed one-time recovery codes, and `POST /api/auth/logout` session invalidation (`401` on subsequent `/api/auth/me`).
- **Role-Header Spoofing Resistance:** `X-Demo-Role: SUPER_ADMIN` returns `401` when unauthenticated (`DEMO_AUTH_ENABLED=false`).
- **RBAC & ABAC:** All 8 roles verified against `V4__rbac_roles_permissions.sql` and `TenantAccessService`; cross-tenant read/claim/release-request/create denied (`404`/`403`).
- **Segregation of Duties:** Enforces `Requester != Reviewer != Approver`, requires verified bank attestation + bank release evidence + zero open discrepancies, and persists `RELEASE_BLOCKED` and SHA-256 hash-chained ledger entries (`GET /api/ledger/verify` `valid: true`).
- **Secret & Hygiene Scans:** `TRACKED_SENSITIVE=PASS` (no tracked `.env`/`.pem`/`.key`/`.crt`/`certs/`/`backups/`), `SECRET_SCAN=PASS`, `npm audit --omit=dev --audit-level=high` (`0` vulnerabilities).

## 2. Remaining Security Gaps
- **Raster OCR (`OCR-PRA-01`):** Open (PNG/JPEG OCR not implemented; PDF-only extraction active).
- **CA-Issued TLS Certificates:** Production deployment still requires replacing staging self-signed TLS certs with CA-issued certificates and secret-manager injection.
- **External Penetration Test:** Independent third-party penetration test not yet performed.
