# Implementation Progress Tracker — Claim-Split FDR Ledger (SIH26265)

**Allowed Statuses**: `NOT_STARTED`, `IN_PROGRESS`, `IMPLEMENTED`, `TESTED`, `BLOCKED`, `DEFERRED`  
**Rule**: A task may be marked `TESTED` only with observed automated test evidence.

| Task ID | Phase | Task Description | Dependencies | Status | Acceptance Criterion |
|---|---|---|---|---|---|
| **T-00** | Phase 0 | Read-only repository audit (`ENTERPRISE_ARCHITECTURE_AUDIT.md`, `SECURITY_GAP_ASSESSMENT.md`, `THREAT_MODEL.md`, `IMPLEMENTATION_ROADMAP.md`) | None | `IMPLEMENTED` | All 4 audit docs match verified repo files & line numbers |
| **T-01** | Phase 1–1B.2 | Enterprise Security Architecture, OWASP Matrix, Phase 1A/1B/1B.1/1B.2 Reviews | T-00 | `IMPLEMENTED` | Non-null active SoD, `PASSWORD_SET_MFA_PENDING` bootstrap recovery, & Flyway test plan documented |
| **T-02** | Phase 2/5 | Forward-only `V3_1` (DDL + `bootstrap_state` id=1), `V3_2__ReconcileInstitutions.java` (portable backfill), `V3_3` (NOT NULL + FK), & `V4__rbac_roles_permissions.sql` | T-01 | `NOT_STARTED` | `V3_1`–`V4` Flyway tests pass on H2 & MySQL 8; `V3_2` rolls back on invalid/colliding codes; `V3_3` enforces FK |
| **T-03** | Phase 2/5 | Forward-only migrations `V5__user_institutions.sql` & `V6__auth_sessions_tokens_events.sql` (official Spring Session JDBC MySQL 8 DDL, MFA, tokens, auth events) | T-02 | `NOT_STARTED` | `initialize-schema=never` verified; `SPRING_SESSION`, MFA, token, and auth-event tables validated |
| **T-04** | Phase 2 | Spring Security `SecurityFilterChain`, Spring Session JDBC, Argon2id, login/logout, CSRF, `HttpOnly`/`SameSite` cookies, & atomic `PESSIMISTIC_WRITE` `BootstrapService` | T-03 | `NOT_STARTED` | Auth ITs verify login, `changeSessionId()`, CSRF, logout/disable revocation, & concurrent bootstrap lock |
| **T-05** | Phase 2 | Login throttling/lockout, invitation acceptance, single-use password reset, TOTP MFA for privileged roles | T-04 | `NOT_STARTED` | Lockout (`429`), expired/reused token rejection, and MFA challenge tests pass |
| **T-06** | Phase 3 | DB-backed permission RBAC (`@PreAuthorize` + deny-by-default) and anti-privilege-escalation rules | T-02, T-04 | `NOT_STARTED` | Users without permission get `403`; self-role-assignment blocked (`403`) |
| **T-07** | Phase 4 | ABAC & multi-tenant isolation (`TenantAccessService`, repository scoping, cross-tenant IDOR/BOLA tests) | T-03, T-06 | `NOT_STARTED` | Institution A cannot read/write Institution B FDRs or documents (`403`/`404`) |
| **T-08** | Phase 5/6 | `V7` & `V8` migrations (`document_metadata` w/ `BIGINT` FK, `security_events`, `bank_verifiers`, `notification_records`, `release_evidence`) | T-03 | `NOT_STARTED` | Migrations validate; security events, bank verifier keys, and release evidence persist |
| **T-09** | Phase 6 | Transactional non-null `ACTIVE` pairwise `users.id` SoD + mandatory `BANK_VERIFIER` `release_evidence` | T-07, T-08 | `NOT_STARTED` | Null IDs, all duplicate-identity combos, multi-role user, disabled user, concurrent race, & missing evidence fail `409`/`403` |
| **T-10** | Phase 7 | Extractor `zlib` decompression cap (`<= 5MB`), PDF page cap, SHA-256 document metadata, authenticated download | T-07, T-08 | `NOT_STARTED` | Crafted PDF bomb rejected; cross-tenant document download returns `403` |
| **T-11** | Phase 8/14 | Correlation ID MDC filter, sanitized `500` `ProblemDetail`, Nginx CSP/security headers | T-04 | `NOT_STARTED` | Correlation IDs in logs; `500` omits stack trace; Nginx headers verified |
| **T-12** | Phase 9 | Enterprise React UI: auth pages, role-specific dashboards, search/pagination, confirmation dialogs, frontend tests | T-04, T-09 | `NOT_STARTED` | `npm run typecheck`, `npm run build`, and frontend component tests pass |
| **T-13** | Phase 11/12 | CI/CD `.github/workflows/ci-security.yml` (Semgrep, Gitleaks, Dependency-Check, `npm audit`, `pip-audit`, Trivy) | T-12 | `NOT_STARTED` | Workflow YAML valid with pinned SHAs and zero unwaived high/critical findings |
| **T-14** | Phase 11 | Real MySQL 8 Testcontainers gate (`mvn -B test -Pmysql-it`) | Docker Desktop | `BLOCKED` | `mysql-it` passes against real MySQL 8.0 once Docker daemon is running |
| **T-15** | Phase 13 | Production deployment docs (`DEPLOYMENT_GUIDE.md`, `PRODUCTION_SECURITY_CHECKLIST.md`, `BACKUP_AND_RECOVERY.md`, `INCIDENT_RESPONSE.md`) | T-11 | `NOT_STARTED` | Runbooks complete with DB user separation and tested backup/restore steps |
