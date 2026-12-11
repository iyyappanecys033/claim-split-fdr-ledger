# Threat Model — Claim-Split FDR Ledger (SIH26265)

**Audit Phase**: Phase 0 (Read-Only Repository Audit)  
**Methodology**: STRIDE + Trust-Boundary Analysis

---

## 1. Trust Boundaries
1. **TB-1 (Browser ↔ Nginx / Backend API)**: Untrusted internet/intranet clients; all inputs, headers, and institution IDs are untrusted.
2. **TB-2 (Backend ↔ Python Extractor Sidecar)**: Untrusted document bytes cross out; untrusted JSON drafts (`{ value, confidence }`) cross back. Extractor has zero DB access.
3. **TB-3 (Bank Verifier ↔ `POST /api/attestations`)**: Signed bank confirmation boundary protected by HMAC-SHA256, `Idempotency-Key`, and monotonic `as_of_ts`.
4. **TB-4 (Backend ↔ MySQL 8)**: Authoritative state & hash-chained `decision_ledger`. Note: A database hash chain detects post-hoc row tampering by readers/operators, but **cannot alone prevent a privileged DBA** with full `UPDATE`/`DELETE` rights from rewriting the entire chain from genesis unless external signed checkpoints are used.

---

## 2. STRIDE Threat Matrix

| ID | Threat (STRIDE) | Target | Current Mitigation Status | Residual Risk / Gap |
|---|---|---|---|---|
| T-01 | **Spoofing** (`X-Demo-Role` header forgery) | `RoleFilter.java` | Mitigated in `prod` (`DEMO_AUTH_ENABLED=false` fails closed `401`) | **CRITICAL**: No real SSO/JWT/Session login exists yet |
| T-02 | **Tampering** (Institution inflates claim or uploads poisoned PDF to change `ACTIVE`/`RELEASED` state) | `fdr_claims` vs `fdr_attestations` | **Verified Mitigated**: Claim edits & OCR drafts write only to `fdr_claims`; `LifecycleStateMachine` reads attested state only | None for claim-split; add separation of duties on release |
| T-03 | **Tampering** (Cross-tenant IDOR / BOLA: Institution A edits or views Institution B's FDR) | `FdrController`, `FdrService` | **Not Implemented** | **CRITICAL**: Any authenticated user in demo mode can read/modify any `instrumentId` |
| T-04 | **Repudiation** (Historical ledger row altered/deleted in MySQL) | `decision_ledger`, `ledger_head` | **Verified Mitigated** (for single-row / partial edits via `SHA256` chain + `PESSIMISTIC_WRITE` lock) | **MEDIUM**: Privileged DBA could rewrite full chain; external signed checkpoints needed |
| T-05 | **Information Disclosure** (Cross-tenant data leak, missing `Security` headers, MySQL unencrypted link) | `FdrService.listInstruments()`, `nginx.conf`, `docker-compose.yml` | Partial (upload files not served inline) | **HIGH**: Missing tenant scoping, missing CSP/security headers, MySQL `useSSL=false` |
| T-06 | **Denial of Service** (Decompression bomb in PDF `FlateDecode` stream, brute-force login) | `extractor/app/parser.py`, auth endpoints | Spring `10MB` upload cap + `4s` extractor timeout | **MEDIUM**: Unbounded `zlib.decompress` in `PdfTextParser`; no login rate limiter yet |
| T-07 | **Elevation of Privilege** (`INSTITUTION_USER` or `AUDITOR` approves release; requester approves own release) | `FdrService.decideRelease` | Role check blocks `INSTITUTION_USER`/`AUDITOR` (`403`) | **HIGH**: Same `REGULATOR_APPROVER` could theoretically approve without independent reviewer/separation-of-duties check |
| T-08 | **Replay / Stale Regression** (Old or duplicate bank attestation re-sent) | `AttestationService.ingest` | **Verified Mitigated**: HMAC-SHA256 (`401`), `Idempotency-Key` replay, `as_of_ts <= current` (`409` + ledger log) | **LOW**: Verify `mysql-it` under real MySQL 8 once Docker is available |
