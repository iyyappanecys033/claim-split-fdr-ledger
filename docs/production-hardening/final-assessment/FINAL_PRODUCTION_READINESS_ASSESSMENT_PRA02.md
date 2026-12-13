# Final Production Readiness Assessment (PRA-02)

- **Date:** 2026-12-13
- **Baseline:** `v1.0` (`3b5b157`) + Sprints 18–22 hardening on `feature/sprint-18-edge-security`
- **Overall Classification:** **APPROVED FOR CONTROLLED STAGING**
- **Unrestricted Production Ready?** **NO**

## 1. Dimension Scorecard

| Dimension | Status | Evidence |
|---|---|---|
| Financial workflows | **PASS** | Full FDR lifecycle, claim-vs-attestation separation, `RELEASED` transition verified (`44/44` H2, `6/6` MySQL 8) |
| Authentication | **PASS** | Argon2id, Spring Session JDBC, `HttpOnly`, CSRF, `PRE_MFA_SETUP`, RFC 6238 TOTP & recovery codes |
| Authorization | **PASS** | 8/8 roles verified against `V4` permissions; `DEF-22-01` fixed in `App.tsx` / `AppShell.tsx` |
| Tenant isolation | **PASS** | Cross-tenant list/read/claim/release/create denied (`404`/`403`) |
| Segregation of duties | **PASS** | `Requester != Reviewer != Approver`, missing evidence & discrepancy blocks (`409` + `RELEASE_BLOCKED`) |
| Audit integrity | **PASS** | SHA-256 hash chain verified (`GET /api/ledger/verify` `valid: true`) |
| Document processing | **PARTIAL** | PDF extraction + decompression-bomb hardening (`13/13` pytest); raster OCR (`OCR-PRA-01`) **OPEN** |
| Database | **PASS** | `fdr_migrator` vs `fdr_app_rw` separation + `ddl-auto: validate` verified |
| Storage | **PASS (with ops gaps)** | Named `fdr_mysql_data` volume + backup/restore scripts; off-host encrypted backup shipping pending |
| Edge security | **PASS (config)** | Nginx TLS 1.2/1.3, HTTP→HTTPS, HSTS, CSP, `nosniff`, `DENY`, rate limits (`docker compose config -q` pass) |
| CI/CD | **IMPLEMENTED** | `.github/workflows/ci-devsecops.yml` (8 jobs + `verification-gate`) |
| Performance | **PASS (baseline)** | `119.08`–`155.74` RPS reads, `35.97` RPS multi-tenant writes, `0` errors |
| Observability | **PARTIAL** | `/actuator/health` liveness/readiness & security audit events; centralized log/metrics stack pending |
| Browser usability | **BLOCKED** | `chrome_devtools` MCP `DevToolsActivePort` missing on host; `tsc` + `vite build` pass |
| Operational readiness | **PARTIAL** | Proposed RPO/RTO documented; formal business sign-off & off-host backups pending |
| Security assurance | **PARTIAL** | `npm audit` `0` vulns, secret/config scan pass; external pentest & CA TLS certs pending |

## 2. Decision Rationale
The application is **APPROVED FOR CONTROLLED STAGING**, not unrestricted production, because:
1. `OCR-PRA-01` (raster PNG/JPEG OCR) remains open.
2. Live Chromium E2E click-through was blocked on the host (`DevToolsActivePort` missing).
3. Production external prerequisites remain open: CA-issued TLS certificates, off-host encrypted backups, centralized monitoring/alerting, formal RPO/RTO sign-off, and independent penetration testing.
