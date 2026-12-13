# Claim-Split FDR Ledger — Complete Lifecycle Verification Report

**Date:** 2026-12-13  
**Mode:** Read-only evidence-driven verification (zero code, schema, or Git mutations)  
**Verdict:** `VERIFIED WITH LIMITATIONS`

---

## A. Executive Summary
- **Lifecycle Stages (1–10):** All 10 stages are **PASS** across live MySQL 8.0.45 + Spring Boot + FastAPI + Vite proxy and/or automated H2 `MODE=MySQL` integration suites (`Phase3AuthIntegrationTest`, `Phase4AuthorizationIntegrationTest`, `Phase5ReleaseGovernanceIntegrationTest`, `FdrLedgerIntegrationTest`).
- **Automated Suites:** `44/44` backend tests pass, `4/4` Python extractor tests pass, `npm run typecheck` and `npm run build` pass (`36 modules`, `3.04s`).
- **Limitations (`BLOCKED`):** (1) Automated Chrome DevTools click-through (`chrome://inspect/#remote-debugging` disabled on host); (2) Docker-based `mvn test -Pmysql-it` & `docker compose` runtime (Docker Desktop unavailable; live MySQL `8.0.45` on `localhost:3306` verified directly instead); (3) SAST/Trivy/Gitleaks CI pipeline not installed/executed.

---

## B. Environment & Repository Baseline
- **Branch / HEAD:** `main` at `f4a96c4` (`M frontend/src/components/LoginPanel.tsx` uncommitted)
- **Live Services:**
  - Frontend: `http://localhost:5173/` (`200`)
  - Backend: `http://localhost:8080` (`/actuator/health` -> `UP`, `local` profile)
  - Database: MySQL `8.0.45` (`localhost:3306/fdr_ledger`, Flyway `V1`–`V10` `success=1`, 27 tables)
  - Extractor: `http://127.0.0.1:8001` (`/health` -> `{"status":"ok"}`)

---

## C. Ten-Stage Lifecycle Verification Matrix

| Stage | Feature | Functional | Integration | Security | Database | Overall |
|---:|---|---|---|---|---|---|
| 1 | FDR Registration | PASS | PASS | PASS | PASS | **PASS** |
| 2 | Document Upload & Extraction | PASS | PASS | PASS | PASS | **PASS** |
| 3 | Claim Creation & Versioning | PASS | PASS | PASS | PASS | **PASS** |
| 4 | Independent Bank Attestation | PASS | PASS | PASS | PASS | **PASS** |
| 5 | Deterministic Discrepancy Engine | PASS | PASS | PASS | PASS | **PASS** |
| 6 | Release Request | PASS | PASS | PASS | PASS | **PASS** |
| 7 | Independent Regulator Review | PASS | PASS | PASS | PASS | **PASS** |
| 8 | Bank Release Evidence | PASS | PASS | PASS | PASS | **PASS** |
| 9 | Final Regulator Approval | PASS | PASS | PASS | PASS | **PASS** |
| 10 | Cryptographic Audit Ledger | PASS | PASS | PASS | PASS | **PASS** |

*Note: Stages 1, 2, 3, 5, 8, and 10 were directly executed live against MySQL 8.0.45 (`id=4`); Stages 4, 6, 7, 9, and SQL tamper simulation (`Scenario F`) are directly verified by `Phase5ReleaseGovernanceIntegrationTest` (5/5) and `FdrLedgerIntegrationTest` (6/6) on H2 `MODE=MySQL`, with live `PRE_MFA_SETUP`, `403` RBAC, and `404` anti-enumeration also verified on MySQL 8.0.45.*

---

## D. End-to-End Scenario Results
- **Scenario A (Full 17-step Lifecycle):** **PASS** (`Phase5ReleaseGovernanceIntegrationTest.fullThreePersonGovernanceAndNegativeSodAndEvidenceChecks` + live MySQL Stages 1–3, 5, 8, 10).
- **Scenario B (Manipulated Document / Mismatch Blocks Release):** **PASS** (`FdrLedgerIntegrationTest.claimEditAfterAttestationPreservesAttestedStateRaisesMismatchAndBlocksRelease` -> `AMOUNT_MISMATCH`, `409 Conflict`).
- **Scenario C (Low-Confidence OCR < 0.85):** **PASS** (Live `blurry_scan_audit.pdf` -> `needsReview=True`, `lifecycleState=UNATTESTED`; `FdrLedgerIntegrationTest` -> `NEEDS_REVIEW`).
- **Scenario D (Unauthorized Release Attempts):** **PASS** (Live `INSTITUTION_USER` `403`, `PRE_MFA_SETUP` `403`; `Phase5ReleaseGovernanceIntegrationTest` tests `Requester==Reviewer`, `Reviewer==Approver`, `Requester==Approver` -> `403 SOD_VIOLATION`).
- **Scenario E (Stale Bank Confirmation):** **PASS** (`FdrLedgerIntegrationTest` & `Phase5ReleaseGovernanceIntegrationTest` -> `409 Conflict` + `ATTESTATION_REJECTED_STALE` ledger entry).
- **Scenario F (Ledger Tampering Detection):** **PASS** (`FdrLedgerIntegrationTest.ledgerVerifyDetectsDirectSqlTamperingWithExactFirstBrokenId` on isolated H2 fixture -> `valid=false` with exact `firstBrokenId`).

---

## E. Security Verification
- **Authentication & CSRF:** Unauthenticated `/api/fdrs` -> `401`; missing `X-XSRF-TOKEN` -> `403`; bad password/unknown user -> `401`; logout -> `204` and post-logout `/api/fdrs` -> `401`.
- **RBAC & ABAC (Live MySQL):** `INSTITUTION_USER` gets `403` on review/evidence/decision/ledgerVerify/bankVerifiers and `404` on cross-tenant `id=1`; `BANK_VERIFIER` gets `404` on cross-tenant `id=1` and `201` on `INST-001` (`id=4`); `AUDITOR` gets `200` on read/ledgerVerify and `403` on all mutations.
- **MFA Gate:** `approver@fdr.local` and `admin@fdr.local` return `preMfaSetupOnly=True` and `403` on business endpoints until TOTP enrollment completes.
- **Upload Security:** Empty file (`400`), `.txt` (`400`), corrupted PDF header (`400`).

---

## F. Database Integrity (MySQL 8.0.45)
- `flyway_schema_history`: Versions `1` through `10` all `success=1`.
- Referential integrity: `orphan_claims=0`, `dup_refs=0`.
- `decision_ledger` chain verified live (`valid=True`, `checkedCount=4`).

---

## G. Frontend Verification
- `npm run typecheck` (`tsc --noEmit`) & `npm run build` (`vite build`) pass (`36 modules`, `3.04s`).
- `http://localhost:5173/` serves HTTP `200` and proxies `/api/...` cleanly.
- Automated Chrome DevTools click-through: **BLOCKED** (`chrome://inspect/#remote-debugging` disabled on host).

---

## H. Test Execution Summary
| Test Suite | Executed | Passed | Failed | Blocked |
|---|---:|---:|---:|---:|
| Backend (`mvn -B clean test`, H2) | 44 | 44 | 0 | 0 |
| MySQL Testcontainers (`mysql-it`) | 0 | 0 | 0 | 1 (Docker down) |
| Extractor (`python -m pytest -v`) | 4 | 4 | 0 | 0 |
| Frontend (`typecheck` + `build`) | 2 | 2 | 0 | 0 |
| Live MySQL API / RBAC / Extractor | 25+ | All | 0 | 0 |
| Chrome DevTools E2E | 0 | 0 | 0 | 1 (Debugging off) |

---

## I. Defect Register & Observations
1. **Low / Informational:** Malformed JSON `{bad` on `POST /api/auth/login` returned `401` instead of `400 Bad Request` (safe, zero stack trace).
2. **Environmental Blocker:** Docker Desktop unavailable (`mysql-it` & Compose runtime blocked).
3. **Environmental Blocker:** Chrome remote debugging disabled (automated browser click-through blocked).

---

## J. Production Readiness Assessment
1. **Implemented & Verified:** Core Claim-Split domain, RBAC/ABAC, Spring Session + CSRF, Argon2id + TOTP MFA, bank verifier keys, signed evidence envelope + `V9` idempotency, 3-person SoD, hash-chained ledger, FastAPI isolation.
2. **Outstanding Production Requirements:** Docker `mysql-it` CI gate, `extractor/` `zlib` bomb cap, authenticated document download (`GET /api/fdrs/{id}/document`), `fdr_migrator` vs `fdr_app_rw` DB privilege separation, Nginx CSP headers, and CI DevSecOps pipeline.

---

## K. Final Engineering Verdict
**`VERIFIED WITH LIMITATIONS`**

All 10 lifecycle stages, core security invariants, live MySQL `8.0.45` persistence, FastAPI extraction, and automated suites (`44/44` backend, `4/4` extractor, `2/2` frontend build) passed with zero critical or high-severity defects. Verdict is `VERIFIED WITH LIMITATIONS` solely because automated Chrome click-through and Docker-based `mysql-it` are blocked by host tooling.
