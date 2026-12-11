# Phase 1A Architecture Decisions & Unresolved Questions

**Project**: Claim-Split FDR Ledger (SIH26265)  
**Mode**: Documentation-only review and correction

---

## 1. Final Architecture Decisions

| Area | Decision | Rationale |
|---|---|---|
| **1. Institution ID Consistency** | Standardize `institutions.id` (`BIGINT PK AUTO_INCREMENT`) + `institutions.code` (`VARCHAR(64) UNIQUE`). Backfill `fdr_instruments.institution_pk_id` (`BIGINT NOT NULL FK -> institutions(id)`) in `V3` from existing `fdr_instruments.institution_id` (`VARCHAR(64)`). `document_metadata.institution_id` and `notification_records.institution_id` use `BIGINT FK -> institutions(id)`. | Eliminates `VARCHAR` vs `BIGINT` FK mismatch without modifying `V1__init.sql` or losing existing records. |
| **2. Session Persistence & CSRF/XSS** | Use **Spring Session JDBC** (`SPRING_SESSION`, `SPRING_SESSION_ATTRIBUTES`) with `HttpOnly; Secure; SameSite=Lax` cookies, `changeSessionId()` on login, and `CookieCsrfTokenRepository.withHttpOnlyFalse()` + `CsrfTokenRequestAttributeHandler`. | Native session rotation, idle/max expiration, and instant server-side revocation on logout/disable/password-change. `HttpOnly` blocks JS cookie reading, while strict Nginx CSP (`no unsafe-inline` scripts) mitigates authenticated XSS `fetch()` actions. |
| **3. Database Privileges** | Separate `fdr_migrator` (DDL), `fdr_app_rw` (DML: `SELECT, INSERT` only on `decision_ledger`/`authentication_events`/`security_events`; `SELECT, UPDATE` on `ledger_head` for `PESSIMISTIC_WRITE`; soft-revokes on `user_roles`/`user_institutions` via `revoked_at`), and `fdr_auditor_ro` (`SELECT` only). | Least-privilege runtime execution; explicitly acknowledges that DB `DELETE` denial alone does not stop a privileged DBA, requiring external signed checkpoints. |
| **4. Bank Identity Provisioning** | Dedicated `bank_verifiers` table (`bank_code`, `key_id` via `X-Bank-Key-Id`, encrypted HMAC secret, `ACTIVE`/`ROTATING`/`REVOKED` status, validity window). `MockBankAttestationAdapter` restricted to `@Profile({"local", "test"})`. | Supports zero-downtime key rotation, instant key revocation, and strict separation from `INSTITUTION_USER` and `REGULATOR_*` identities while preserving HMAC, canonical JSON, idempotency, and monotonic `as_of_ts`. |
| **5. Secure Bootstrap** | One-time `BootstrapService` gated by `BOOTSTRAP_ENABLED=true`, `users` count `= 0`, and `bootstrap_state.completed = FALSE`. Delivers single-use hashed activation token out-of-band, enforces password set + TOTP MFA enrollment, disables itself, and logs `BOOTSTRAP_SUPER_ADMIN_PROVISIONED` in `security_events`. | Zero hardcoded or default production passwords. |
| **6. Role-Permission Mapping** | Complete 8 × 23 RBAC matrix (`SUPER_ADMIN`, `SECURITY_ADMIN`, `INSTITUTION_ADMIN`, `INSTITUTION_USER`, `BANK_VERIFIER`, `REGULATOR_REVIEWER`, `REGULATOR_APPROVER`, `AUDITOR`). `INSTITUTION_ADMIN` scoped strictly to own `user_institutions`; self-role-assignment forbidden; `EXTRACTOR_WORKER` remains internal-only. | Prevents horizontal/vertical privilege escalation and preserves extractor isolation. |

---

## 2. Unresolved Decisions (Require Owner Input Before Relevant Phase)

1. **External Ledger Checkpoint Target (Phase 8 / 13)**: Choose target append-only store for periodic signed ledger checkpoints (e.g., AWS S3 Object Lock vs. external WORM audit service).
2. **Malware Scanning Integration (Phase 7 / 13)**: Decide whether to add a ClamAV sidecar container on the `internal` Docker network or delegate scanning to an external object store.
3. **Notification Delivery Channels (Phase 6 / 13)**: Confirm whether `notification_records` is in-app only for v1 or requires SMTP/webhook dispatch in `prod`.
4. **Spring Session JDBC Dependency Approval (Phase 2)**: Confirm adding `spring-session-jdbc` in Phase 2 `backend/pom.xml` (no dependencies were added in Phase 1A).

---

## 3. Implementation Prerequisites Before Starting Phase 2

- [ ] Explicit user approval to begin **Phase 2** (Spring Security, `spring-session-jdbc`, `V3`–`V6` migrations).
- [ ] Optional but recommended: initialize Git baseline (`git init -b main`, verify `.gitignore`, commit Phase 0/1/1A baseline).
- [ ] Start Docker Desktop when ready to run `mvn -B test -Pmysql-it` (`T-14`) against real MySQL 8.
