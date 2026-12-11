# Security Gap Assessment — Claim-Split FDR Ledger (SIH26265)

**Audit Phase**: Phase 0 (Read-Only Repository Audit)  
**Classification**: Verified Issues vs. Not Implemented vs. Not Tested

---

## 1. Authentication & Session Management Assessment
- **[CRITICAL] Demo-Only Header Authentication (`Verified Issue` / `Not Implemented` for Prod Auth)**
  - **Location**: `backend/src/main/java/com/fdrledger/config/RoleFilter.java:18-68`
  - **Evidence**: `RoleFilter` trusts client-supplied `X-Demo-Role` and `X-Actor-Id` headers when `fdr.auth.demo-enabled=true` (and defaults to `Role.INSTITUTION_USER` if omitted). When `prod` is active with `DEMO_AUTH_ENABLED=false`, all `/api/fdrs/**` and `/api/ledger/**` endpoints fail closed with `401`, meaning **no production user login mechanism exists yet**.
  - **Recommended Correction**: Replace `RoleFilter` with Spring Security (`SecurityFilterChain`), server-side sessions (`HttpOnly`, `Secure`, `SameSite=Lax`), Argon2id password hashing, CSRF protection, login throttling, and optional/policy MFA.

- **[HIGH] Unauthenticated `GET /api/fdrs`, `GET /api/fdrs/{id}`, and `GET /api/ledger/**` When Demo Auth Is Enabled (`Verified Issue`)**
  - **Location**: `backend/src/main/java/com/fdrledger/api/FdrController.java:28-45`, `backend/src/main/java/com/fdrledger/api/LedgerController.java:22-30`
  - **Evidence**: Read endpoints do not call `requireRole(...)` or check `ActorContext` permissions. Any caller in demo mode can read all instruments and the full `decision_ledger`.
  - **Recommended Correction**: Enforce deny-by-default Spring Security `@PreAuthorize` permissions (`FDR_READ`, `LEDGER_READ`, `LEDGER_VERIFY`) and tenant scoping.

---

## 2. Authorization, RBAC, ABAC & Tenant Isolation Assessment
- **[CRITICAL] Missing Multi-Tenant / Institution Isolation — IDOR & BOLA (`Verified Issue`)**
  - **Location**: `backend/src/main/java/com/fdrledger/service/FdrService.java:47-105`, `FdrService.java:108-169`
  - **Evidence**: `listInstruments()` returns `findAllByOrderByIdDesc()` across all institutions. `getInstrumentDetail(id)`, `submitManualClaim(id, ...)`, `requestRelease(id, ...)`, and `DocumentExtractionService.handleUpload(id, ...)` accept any `instrumentId` without checking whether the authenticated user belongs to `instrument.getInstitutionId()`. Furthermore, `registerInstrument` trusts `req.institutionId()` from the request body (`FdrService.java:50`).
  - **Recommended Correction**: Resolve allowed `institution_id`s from server-side `user_institutions`, enforce repository-level tenant filtering, and bind `registerInstrument` to an authorized institution for the authenticated actor.

- **[HIGH] Missing Separation of Duties on Release Approval (`Verified Issue`)**
  - **Location**: `backend/src/main/java/com/fdrledger/service/FdrService.java:172-224`
  - **Evidence**: `decideRelease` checks `Role.REGULATOR_APPROVER`, but does not check that `actor.actorId()` differs from the `REQUESTED` actor or reviewer, nor does it require independent bank release evidence.
  - **Recommended Correction**: Enforce `requesterId != approverId` (and separate `REGULATOR_REVIEWER` vs `REGULATOR_APPROVER` where configured) plus bank release evidence checks.

- **[MEDIUM] Coarse Enum Roles Instead of DB-Backed Permission RBAC (`Not Implemented`)**
  - **Location**: `backend/src/main/java/com/fdrledger/domain/model/Role.java:3-9`
  - **Evidence**: Only 5 static enum values exist; no `users`, `roles`, `permissions`, `user_roles`, or `role_permissions` tables exist.

---

## 3. Database & Migration Security Assessment
- **[HIGH] Single Database User With Schema Privileges (`Verified Issue` in `docker-compose.yml`)**
  - **Location**: `docker-compose.yml:15-17`, `docker-compose.yml:51-52`
  - **Evidence**: `backend` connects with `DB_USER`, which is the same MySQL user created with full privileges on `MYSQL_DATABASE`, allowing runtime SQL to alter/drop tables or tamper with `decision_ledger` if compromised.
  - **Recommended Correction**: Separate migration user (runs Flyway) from runtime app user (`SELECT, INSERT, UPDATE` only; `NO UPDATE/DELETE` on `decision_ledger` and `release_approvals`).

- **[MEDIUM] MySQL TLS Disabled in Compose JDBC URL (`Verified Issue`)**
  - **Location**: `docker-compose.yml:50`
  - **Evidence**: `useSSL=false&allowPublicKeyRetrieval=true` disables transport encryption between `backend` and `mysql`.
  - **Recommended Correction**: Require TLS (`sslMode=REQUIRED` / `VERIFY_CA`) in production `DB_URL`.

- **[LOW] `H2` Dependency in `runtime` Scope (`Verified Issue`)**
  - **Location**: `backend/pom.xml:56-59`
  - **Evidence**: `com.h2database:h2` is in `runtime` scope (added to support `application-local.yml`). Keep it strictly off `prod` or guard against accidental H2 usage in `prod` (already mitigated by `application-prod.yml` requiring `${DB_URL}`).

---

## 4. Extractor & Document Handling Security Assessment
- **[MEDIUM] Local Filesystem Upload Storage Without SHA-256 Metadata or Download Auth (`Verified Issue` / `Incomplete`)**
  - **Location**: `backend/src/main/java/com/fdrledger/service/DocumentExtractionService.java:173-181`
  - **Evidence**: `storeFileSafely` writes to `properties.upload().storageDir()` with a random UUID filename (good: prevents path traversal and inline serving), but no `document_metadata` table records SHA-256 hashes, page counts, or tenant ownership, and no authenticated retrieval endpoint exists.

- **[MEDIUM] No Explicit Upload Size / Page Cap Inside Python Extractor (`Potential Issue`)**
  - **Location**: `extractor/app/main.py:14-22`, `extractor/app/parser.py:92-123`
  - **Evidence**: Spring enforces `10MB` (`application.yml:17-18`), and `extractor` is on an internal-only Docker network (`docker-compose.yml:27-28`), but `extractor` itself does not enforce a max content length or `zlib` decompression bomb cap (`max_length` in `zlib.decompress` / `decompressobj().decompress(raw, MAX_SIZE)`).
  - **Recommended Correction**: Cap `zlib` decompressed stream size and total file bytes inside `extractor` to prevent memory exhaustion from crafted PDFs.

---

## 5. Frontend Security Assessment
- **[MEDIUM] No Content-Security-Policy (CSP) or Security Headers in Nginx (`Verified Issue`)**
  - **Location**: `frontend/nginx.conf:1-21`
  - **Evidence**: Nginx proxies `/api/` and serves static files, but sets no `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, or `Referrer-Policy` headers.
- **[LOW] Plain HTTP Listener in Nginx (`Verified Issue`)**
  - **Location**: `frontend/nginx.conf:2`, `docker-compose.yml:76`
  - **Evidence**: TLS termination is delegated to an upstream reverse proxy (documented in `DEPLOY.md:23`), which must be present in production.

---

## 6. Deployment & Test Coverage Assessment
- **[HIGH] MySQL 8 Integration Suite Not Executed (`Not Tested` / `BLOCKED`)**
  - **Location**: `backend/pom.xml:90-110`, `backend/src/test/resources/application-mysql-it.yml`
  - **Evidence**: `mvn -B test -Pmysql-it` has not been run because Docker Desktop daemon is unavailable on the host. H2 `MODE=MySQL` does not guarantee identical `SELECT ... FOR UPDATE` locking or Flyway DDL behavior on real MySQL 8.
- **[HIGH] No CI/CD Security Scanning Pipelines (`Not Implemented`)**
  - **Evidence**: No `.github/workflows/` exists for SAST (Semgrep), secret scanning (Gitleaks), dependency scanning (OWASP Dependency-Check / `npm audit` / `pip-audit`), or container scanning (Trivy).
- **[MEDIUM] Local `.env` File Created for Staged Demo (`Operational Note`)**
  - **Location**: `.env` (gitignored in `.gitignore:1`)
  - **Evidence**: `.env` exists locally with `DEMO_AUTH_ENABLED=true` and `VITE_DEMO_MODE=true` for the local demo; must never be reused in production.
