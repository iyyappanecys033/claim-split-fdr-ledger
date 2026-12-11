# Implementation Roadmap — Claim-Split FDR Ledger (SIH26265)

**Audit Phase**: Phase 0 (Read-Only Repository Audit Complete)  
**Rule**: Preserve all verified Phase 0 invariants (`CanonicalJsonService`, `LifecycleStateMachine`, `DiscrepancyEngine`, `UploadValidator`, `LedgerService`, `V1__init.sql`, `V2__ledger_head.sql`). Add only forward-only Flyway migrations (`V3__...`, `V4__...`).

---

## Prioritized Implementation Plan

| Priority | Phase | Scope & Deliverables | Key Target Files / Migrations |
|---|---|---|---|
| **P0** | **Phase 1: Security Architecture & OWASP Matrix** | Document OWASP Top 10:2025 mapping (`docs/OWASP_SECURITY_IMPLEMENTATION_MATRIX.md`) and initialize `docs/IMPLEMENTATION_PROGRESS.md`. | `docs/` |
| **P0** | **Phase 2: Production Authentication** | Spring Security `SecurityFilterChain`, Argon2id password hashing, HttpOnly/SameSite/CSRF server-side sessions, login/logout, invitation & password-reset token hashes, login throttling/lockout, auth event logging, optional/policy MFA for privileged roles. | `V3__auth_rbac_tenants.sql`, `security/`, `AuthController` |
| **P0** | **Phase 3: Enterprise RBAC** | Database-backed `roles`, `permissions`, `user_roles`, `role_permissions` for all 8 roles (`SUPER_ADMIN`, `INSTITUTION_ADMIN`, `INSTITUTION_USER`, `BANK_VERIFIER`, `REGULATOR_REVIEWER`, `REGULATOR_APPROVER`, `AUDITOR`, `SECURITY_ADMIN`); deny-by-default `@PreAuthorize` enforcement. | `V3__auth_rbac_tenants.sql`, `PermissionEvaluator` |
| **P0** | **Phase 4: ABAC & Multi-Tenant Isolation** | `institutions` & `user_institutions`; server-side tenant resolution preventing IDOR/BOLA on list, detail, claim, document, and release endpoints; separation of duties (`requester != reviewer != approver`). | `TenantAccessService`, repository scoping, cross-tenant integration tests |
| **P1** | **Phase 5: Database & Migration Security** | `document_metadata`, `notification_records`, `security_events`, `authentication_events`; separate Flyway migration user vs least-privilege runtime DB user; MySQL TLS config. | `V4__audit_docs_notifications.sql`, `docker-compose.yml` |
| **P1** | **Phase 6: Complete FDR Workflows** | Full Institution, Bank Verifier (with explicit dev-only mock adapter), Regulatory Reviewer/Approver (with bank release evidence), Auditor (read-only + export), and Admin workflows. | `backend/src/main/java/com/fdrledger/...` |
| **P1** | **Phase 7: Document & OCR Security** | Decompression-bomb size cap in `extractor/app/parser.py`, SHA-256 `document_metadata`, authenticated tenant-scoped attachment retrieval, safe malformed PDF tests. | `extractor/app/parser.py`, `DocumentExtractionService.java` |
| **P1** | **Phase 8 & 14: OWASP Hardening & Observability** | Correlation ID MDC filter, structured logging, Nginx CSP & security headers, centralized exception handling without stack traces in `prod`. | `CorrelationIdFilter.java`, `frontend/nginx.conf`, `GlobalExceptionHandler.java` |
| **P2** | **Phase 9: Frontend Enterprise Experience** | Login, invitation, password reset, MFA, session-expired/403/404 pages; role-specific dashboards (Institution, Bank Verifier, Regulator, Auditor, Admin); search/filter/pagination; frontend tests. | `frontend/src/...` |
| **P2** | **Phase 11 & 12: Security Validation & CI/CD** | GitHub Actions CI/CD (SAST/Semgrep, Gitleaks, OWASP Dependency-Check, `npm audit`, `pip-audit`, Trivy, SBOM, MySQL 8 `mysql-it`). | `.github/workflows/ci-security.yml` |
| **P2** | **Phase 13: Production Deployment Docs** | `docs/DEPLOYMENT_GUIDE.md`, `docs/PRODUCTION_SECURITY_CHECKLIST.md`, `docs/BACKUP_AND_RECOVERY.md`, `docs/INCIDENT_RESPONSE.md`. | `docs/` |

---

## Immediate Next Step
Await user confirmation to proceed from **Phase 0 (Read-Only Audit)** into **Phase 1 (OWASP Security Architecture)** and **Phase 2–4 (Spring Security + RBAC + ABAC/Tenant Isolation)**.
