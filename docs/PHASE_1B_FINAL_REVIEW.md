# Phase 1B — Final Pre-Implementation Security Review

**Project:** Claim-Split FDR Ledger (SIH26265)  
**Mode:** STRICT DOCUMENTATION-ONLY  
**Baseline Verified:** `V1__init.sql` & `V2__ledger_head.sql` untouched; `backend/` (`pom.xml`: Spring Boot `3.4.3`, Java `21`), `extractor/` (`FastAPI`), `frontend/` (`React 19`, `Vite 6`, `Tailwind 4`).

---

## 1. Safeguard-by-Safeguard Decisions

### A. Legacy Institution Identity Reconciliation (`V3`)
- **Decision**: Preserve `fdr_instruments.institution_id` (`VARCHAR(64)`) in `V1` untouched. Add `institution_pk_id BIGINT NULL` in `V3`, seed `institutions(code, name, status)` using exact `TRIM(institution_id)` and explicit provisional label `CONCAT('PROVISIONAL - ', TRIM(institution_id))` (`status = 'PROVISIONAL'`), and backfill `institution_pk_id`.
- **Reconciliation & Failure Behavior**: Run pre-backfill checks for `NULL`/blank `institution_id`, case-insensitive code collisions, and post-backfill `institution_pk_id IS NULL`. Any unmatched/invalid row aborts `V3` (`SIGNAL SQLSTATE '45000'`); never silently assign a default institution.
- **Deprecation Plan**: Legacy `fdr_instruments.institution_id` remains read-only during Phases 2–6 and is deprecated in `V9+` after all queries/DTOs migrate to `institution_pk_id`.

### B. Spring Session JDBC & Machine Authentication
- **Decision**: Add `spring-session-jdbc` (managed by `spring-boot-starter-parent:3.4.3`, Spring Session `3.4.x`) in Phase 2 with `spring.session.jdbc.initialize-schema=never`. **Flyway (`V6`) owns `SPRING_SESSION` and `SPRING_SESSION_ATTRIBUTES` exclusively** (official MySQL 8 DDL with `ON DELETE CASCADE`).
- **Session & CSRF**: `changeSessionId()` on login; idle (`30m`) + max (`8h`) expiry; logout, password-reset, and disablement revoke sessions via `FindByIndexNameSessionRepository`. React acquires `XSRF-TOKEN` (`CookieCsrfTokenRepository.withHttpOnlyFalse()` + `CsrfTokenRequestAttributeHandler`) and sends `X-XSRF-TOKEN`.
- **Machine Auth**: CSRF exemptions apply **only** to `/api/attestations` and bank release-evidence endpoints. `X-Bank-Key-Id` never authenticates by itself; backend validates `bank_verifiers` status/validity window, constant-time HMAC-SHA256 over canonical sorted-key JSON, `Idempotency-Key`, and monotonic `as_of_ts`.
- **`HttpOnly` vs. XSS**: `HttpOnly` blocks JS `document.cookie` exfiltration, **not** authenticated in-origin `fetch()` calls by an XSS payload; strict Nginx CSP (`script-src 'self'`), React escaping, and `nosniff` are mandatory.

### C. Least-Privilege Database Execution
- **Decision**: Separate `fdr_migrator` (DDL only, CI/deploy Flyway job), `fdr_app_rw` (runtime DML only; `spring.flyway.enabled=false` in `prod`), and `fdr_auditor_ro` (`SELECT` only).
- **Runtime Permissions**: `SPRING_SESSION*` (`SELECT, INSERT, UPDATE, DELETE` for cleanup/revocation); `invitation_tokens`/`password_reset_tokens` (`SELECT, INSERT, UPDATE` via `used_at`); `mfa_credentials`/`user_roles`/`user_institutions` (`SELECT, INSERT, UPDATE` via `revoked_at`); `decision_ledger`/`authentication_events`/`security_events` (`SELECT, INSERT` ONLY); `ledger_head` (`SELECT, UPDATE` for `LedgerService` `PESSIMISTIC_WRITE`).
- **MySQL 8 Privilege Test Plan**: Verify `fdr_app_rw` fails with `ERROR 1142` on `CREATE TABLE`, `ALTER TABLE`, `UPDATE decision_ledger`, and `DELETE FROM decision_ledger`, while `LedgerService` and `SPRING_SESSION` succeed.

### D. Atomic One-Time `SUPER_ADMIN` Bootstrap
- **Decision**: `BootstrapService` runs inside `@Transactional` with `SELECT * FROM bootstrap_state WHERE id = 1 FOR UPDATE` (`PESSIMISTIC_WRITE`), gating on `BOOTSTRAP_ENABLED=true`, `users` count `= 0`, and `bootstrap_state.completed = FALSE`.
- **Token & Recovery**: CSPRNG 32-byte token stored as `SHA-256` hash (`1h` TTL), never printed to normal logs. Requires Argon2id password + TOTP MFA enrollment. Sets `bootstrap_state.completed = TRUE` and logs `BOOTSTRAP_SUPER_ADMIN_PROVISIONED` to `security_events`. Ordinary APIs cannot reset `bootstrap_state`; interrupted setup recovers via offline DB runbook only.

### E. Identity-Based Separation of Duties (SoD)
- **Decision**: Compare **immutable `users.id` (`Long`)** inside a `@Transactional` lock (`PESSIMISTIC_WRITE` / `@Version` on `fdr_instruments`) for `requesterUserId != reviewerUserId != approverUserId`, preventing multi-role bypass and concurrent approval races.
- **Bank Evidence & Accounts**: Mandatory `release_evidence` comes only from dedicated `BANK_VERIFIER` machine identities (`bank_verifiers.id`). Disabled users (`status != 'ACTIVE'`) have sessions revoked; shared accounts are prohibited; delegated accounts require distinct `users.id`.

---

## 2. Exact Schema & Authentication Assumptions
- `V1` and `V2` remain untouched.
- `spring-session-jdbc` is NOT yet in `backend/pom.xml` (`UNVERIFIED` in build until added in Phase 2).
- H2 `MODE=MySQL` compatibility with `V3` (`SIGNAL SQLSTATE` — may need MySQL-specific migration or Java Flyway callback if H2 rejects `SIGNAL`) and `V6` (`BLOB` + `ON DELETE CASCADE`) must be verified during Phase 2.

---

## 3. Migration Dependency & Ordering Review
`V1__init.sql` → `V2__ledger_head.sql` → `V3__institutions_and_users.sql` (`institutions`, `users`, `bootstrap_state`, `fdr_instruments.institution_pk_id`) → `V4__rbac_roles_permissions.sql` (8 roles, 23 permissions, `user_roles`) → `V5__user_institutions.sql` (`user_institutions`) → `V6__auth_sessions_tokens_events.sql` (`SPRING_SESSION*`, `mfa_credentials`, tokens, `authentication_events`) → `V7__document_metadata_security_events.sql` (`document_metadata`, `security_events`, `bank_verifiers`) → `V8__notifications_and_release_evidence.sql` (`notification_records`, `release_evidence`). No circular FKs exist.

---

## 4. MySQL-Specific Risks
1. **`SIGNAL SQLSTATE '45000'` in `V3`**: Works in MySQL 8 stored programs/triggers, but **not** in top-level Flyway SQL scripts or H2! **Resolution**: Implement the `V3` reconciliation fail-closed check in a Flyway Java-based migration (`V3_1__...` or `Callback`) or SQL `INSERT`/constraint check that works identically in MySQL 8 and H2.
2. **`SPRING_SESSION` DDL**: Must match Spring Session `3.4.x` MySQL 8 script exactly (`ROW_FORMAT=DYNAMIC` if needed for InnoDB index length).
3. **Real MySQL 8 Verification**: `mvn -B test -Pmysql-it` (`T-14`) is currently `BLOCKED` because Docker Desktop is not running.

---

## 5. Required Acceptance Test Cases (Phases 2–6)
1. `V3` reconciliation failure on unmatched/null `institution_id` + provisional backfill success.
2. Spring Security login, `changeSessionId()` rotation, CSRF `403` without `X-XSRF-TOKEN`, logout/disablement session revocation, `429` lockout, TOTP MFA challenge.
3. Atomic concurrent `BootstrapService` (2 threads -> only 1 `SUPER_ADMIN` provisioned).
4. Cross-tenant IDOR/BOLA (`Inst A` vs `Inst B` -> `403`/`404`) + `INSTITUTION_ADMIN` cross-institution/self-role-assignment `403`.
5. Transactional `users.id` SoD (`requester == approver`, `reviewer == approver`, multi-role user, missing `release_evidence` -> `409`/`403`).
6. Real MySQL 8 `fdr_app_rw` privilege denial (`DELETE`/`CREATE` denied, `LedgerService` `PESSIMISTIC_WRITE` passes).

---

## 6. Unresolved Decisions & Target Phase
- External ledger checkpoint store (Phase 8/13)
- Malware scanning sidecar vs. object-store scan (Phase 7/13)
- Notification delivery channels beyond in-app (Phase 6/13)

---

## 7. Implementation Prerequisites & Final Recommendation
- **Prerequisites**: Owner approval for Phase 2 (`spring-session-jdbc` + `V3`–`V6`), Docker Desktop running for `mysql-it`, and (recommended) Git baseline initialization.
- **Final Recommendation**: **READY FOR PHASE 2** (with the `V3` reconciliation check implemented via a Flyway Java migration/callback rather than top-level `SIGNAL SQLSTATE` so both MySQL 8 and H2 `MODE=MySQL` execute cleanly).
