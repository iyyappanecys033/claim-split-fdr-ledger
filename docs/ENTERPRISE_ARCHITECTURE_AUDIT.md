# Enterprise Architecture Audit — Claim-Split FDR Ledger (SIH26265)

**Audit Phase**: Phase 0 (Read-Only Repository Audit)  
**Date**: 2026-12-11  
**Git Status**: Not a Git repository (`git status` returned `fatal: not a git repository`).  
**Baseline Test Evidence**:
- Backend (`mvn -B clean test` on H2 `MODE=MySQL`): 20 tests passed (0 failures, 0 skipped).
- Backend MySQL 8 Testcontainers (`mvn -B test -Pmysql-it`): **NOT_TESTED / BLOCKED** (Docker Desktop daemon unavailable).
- Extractor (`pytest -v`): 4 passed.
- Frontend (`npm run typecheck && npm run build`): Passed.

---

## 1. Existing Architecture Diagram

```
+-----------------------+       HTTP/80 (Nginx)       +----------------------------+
|   React 19 SPA        | --------------------------> |  nginx-unprivileged:1.27   |
|  (Vite 6, Tailwind 4) |   /api/* proxy              |  (Static dist/ + proxy)    |
+-----------------------+                             +-------------+--------------+
                                                                    |
                                                      HTTP/8080     | (edge network)
                                                                    v
+-----------------------+   HTTP (4s timeout,         +----------------------------+
|  Python FastAPI       | <-------------------------- |  Spring Boot 3.4.3 (Java21)|
|  Extractor Sidecar    |   internal network only)    |  - RoleFilter (demo-only)  |
|  (pdf_text/fallback)  |                             |  - Domain Services         |
|  [Zero DB Access]     |                             |  - Flyway V1, V2           |
+-----------------------+                             +-------------+--------------+
                                                                    |
                                                      JDBC/3306     | (internal network)
                                                                    v
                                                      +----------------------------+
                                                      |  MySQL 8.0                 |
                                                      |  - fdr_instruments         |
                                                      |  - fdr_claims              |
                                                      |  - fdr_attestations        |
                                                      |  - fdr_discrepancies       |
                                                      |  - release_approvals       |
                                                      |  - deadline_alerts         |
                                                      |  - decision_ledger         |
                                                      |  - ledger_head (row lock)  |
                                                      +----------------------------+
```

---

## 2. Actual Technology Versions (Verified from Manifests)

| Layer | Technology | Verified Version / Source |
|---|---|---|
| Backend Runtime | Java | `21` (`backend/pom.xml:20`) |
| Backend Framework | Spring Boot | `3.4.3` (`backend/pom.xml:10`) |
| Persistence / Migration | Spring Data JPA, Flyway, MySQL Connector/J | Managed by `spring-boot-starter-parent:3.4.3` (`backend/pom.xml:29-48`) |
| Test DB | H2 (`runtime` scope for `local` profile & `test`) + Testcontainers `mysql`/`junit-jupiter` | `backend/pom.xml:56-73` |
| Extractor | Python 3.11+ (`3.14.7` in local `.venv`), FastAPI `>=0.115.12`, Pydantic `>=2.12.0` | `extractor/requirements.txt:1-6`, `extractor/Dockerfile:1` |
| Frontend | React `^19.0.0`, TypeScript `^5.7.3`, Vite `^6.2.0`, Tailwind CSS `^4.0.14` | `frontend/package.json:11-23` |
| Container Base Images | `eclipse-temurin:21-jre`, `python:3.11-slim`, `nginxinc/nginx-unprivileged:1.27-alpine`, `mysql:8.0` | `backend/Dockerfile`, `extractor/Dockerfile`, `frontend/Dockerfile`, `docker-compose.yml` |

---

## 3. Existing Implemented Features

1. **Claim-Attestation Separation**: `fdr_claims` and `fdr_attestations` are separate tables (`V1__init.sql:13-47`). `FdrService.saveClaimRevision` (`FdrService.java:117-144`) creates versioned claims without mutating attestations or `lifecycle_state`.
2. **Signed, Idempotent, Monotonic Attestation Ingestion**: `AttestationService.ingest` (`AttestationService.java:58-144`) enforces `Idempotency-Key`, verifies `X-Attestation-Signature` via constant-time `CanonicalJsonService.verifyHmacSha256` (`CanonicalJsonService.java:54-67`), rejects stale `as_of_ts` with `409 Conflict` + `REQUIRES_NEW` ledger rejection entry, and commits attestation, state transition, discrepancy recomputation, and ledger append in one transaction.
3. **Discrepancy Engine**: `DiscrepancyEngine.evaluate` (`DiscrepancyEngine.java:29-80`) deterministically detects `MISSING_ATTESTATION`, `STATUS_NOT_ACTIVE`, `AMOUNT_MISMATCH`, `MATURITY_MISMATCH`, and `BANK_MISMATCH`.
4. **Lifecycle State Machine**: `LifecycleStateMachine` (`LifecycleStateMachine.java:11-84`) enforces attestation-driven transitions (`UNATTESTED`, `ACTIVE`, `EXPIRING_SOON`, `MATURED`, `RENEWED`, `RELEASE_REQUESTED`, `RELEASED`) and release gates.
5. **Tamper-Evident Decision Ledger**: `LedgerService.append` (`LedgerService.java:30-50`) locks `ledger_head` (`id = 1`, `PESSIMISTIC_WRITE` from `V2__ledger_head.sql`), computes `SHA256(prev_hash + canonical_event_json)`, and verifies the full chain via `GET /api/ledger/verify`.
6. **Isolated Extractor Sidecar**: `extractor/app/main.py` & `parser.py` parse PDF text streams (`PARSER_MODE=pdf_text`) or fallback text with zero DB credentials.
7. **Deadline Alert Scheduler**: `DeadlineAlertScheduler.evaluateDeadlines` (`DeadlineAlertScheduler.java:36-74`) prevents duplicate alerts via `UNIQUE(instrument_id, rule_code, attested_maturity_date)`.
8. **Fail-Closed `prod` Profile Guard**: `ProdSecurityValidator` (`ProdSecurityValidator.java:15-48`) rejects blank, `< 32` byte, or dev/demo `ATTESTATION_HMAC_SECRET` values in `prod`.

---

## 4. Incomplete / Missing Enterprise Features

1. **Production Authentication (Not Implemented)**: Only demo header auth (`RoleFilter.java`) exists; no Spring Security filter chain, login/logout, Argon2id password hashing, sessions/cookies, password reset, MFA, or invitation flow.
2. **Enterprise RBAC & Permission Store (Not Implemented)**: Only 5 enum roles (`Role.java`); no `users`, `roles`, `permissions`, `user_roles`, or `role_permissions` tables; no `REGULATOR_REVIEWER`, `INSTITUTION_ADMIN`, `SUPER_ADMIN`, `SECURITY_ADMIN`, or `BANK_VERIFIER` distinction.
3. **ABAC & Multi-Tenant Isolation (Not Implemented)**: `FdrService.listInstruments()` (`FdrService.java:67-71`) returns all instruments across all institutions; `getInstrumentDetail(id)` (`FdrService.java:74-105`) and all mutating endpoints perform zero tenant/institution ownership checks (`IDOR`/`BOLA` exposure).
4. **Separation of Duties on Release (Incomplete)**: `FdrService.decideRelease` (`FdrService.java:172-224`) checks `REGULATOR_APPROVER` role, but does not verify `approverId != requesterId` or separate reviewer vs approver sign-off, nor require independent bank release evidence.
5. **Document Retrieval & Metadata Governance (Incomplete)**: Uploaded files are stored locally in `uploads/` (`DocumentExtractionService.java:173-181`) with no `document_metadata` table, no SHA-256 document hash, no authenticated tenant-scoped download endpoint, and no malware/page-count check.
6. **Frontend Enterprise Views (Incomplete)**: Single 3-panel demo SPA (`App.tsx`); lacks login, session expiry, role-specific dashboards, search/pagination, and accessible modal confirmations.
7. **CI/CD & Security Scanning (Not Implemented)**: No `.github/workflows/` directory exists; no SAST, Gitleaks, Trivy, or dependency scanning pipelines.
8. **Observability & Correlation IDs (Not Implemented)**: No MDC correlation ID filter, no structured JSON logging config, and no `security_events` / `authentication_events` audit tables.
