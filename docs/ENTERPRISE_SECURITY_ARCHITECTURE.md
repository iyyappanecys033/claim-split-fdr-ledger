# Enterprise Security Architecture — Claim-Split FDR Ledger (SIH26265)

**Phase**: Phase 1 / 1A (Design & Documentation Only)  
**Baseline**: Phase 0 Audit (`ENTERPRISE_ARCHITECTURE_AUDIT.md`, `SECURITY_GAP_ASSESSMENT.md`, `THREAT_MODEL.md`)  
**Invariant Rule**: Preserve `CanonicalJsonService`, `LifecycleStateMachine`, `DiscrepancyEngine`, `UploadValidator`, `LedgerService`, `V1__init.sql`, and `V2__ledger_head.sql`.

---

## 1. Git Repository Baseline Recommendation

Neither `c:\Users\Iyyappan E\Folders\Desktop\IBM\.git` nor `..\.git` exists. `.gitignore` already excludes `.env`, `*.log`, `backend/target/`, `backend/uploads/`, `extractor/.venv/`, `frontend/node_modules/`, `frontend/dist/`, and `eval/data/`.

**Safest non-destructive procedure (manual execution by owner):**
1. Add `uploads/` (root) to `.gitignore` if runtime uploads land at repo root.
2. Run `git init -b main` in `c:\Users\Iyyappan E\Folders\Desktop\IBM`.
3. Run `git check-ignore -v .env` to verify secrets and build artifacts are excluded.
4. Commit baseline (`git add . && git commit -m "chore: baseline Claim-Split FDR Ledger"`) and tag `v1.0-phase0-baseline`.

---

## 2. Target System Architecture & Trust Boundaries

```mermaid
flowchart LR
  Browser["Browser (React 19 SPA)"] -->|"HTTPS (TLS 1.3)\nHttpOnly Session Cookie + X-XSRF-TOKEN"| Gateway["HTTPS Reverse Proxy / Gateway"]
  Gateway -->|"HTTP/8080 (edge)"| Nginx["Nginx Unprivileged\n(Static dist/ + /api proxy + CSP)"]
  Nginx -->|"HTTP/8080 (edge)"| Backend["Spring Boot 3.4.3\n(Spring Security, Spring Session JDBC,\nRBAC+ABAC, Domain Services)"]
  Backend -->|"HTTP/8001 (internal, 4s timeout)\nUntrusted Drafts Only"| Extractor["Python FastAPI Extractor\n(pdf_text / fallback, zlib cap,\nZERO DB Access)"]
  Backend -->|"JDBC + TLS\nfdr_app_rw (least privilege)"| MySQL["MySQL 8.0 (internal)\nFlyway V1..V8"]
  Flyway["Flyway Job\nfdr_migrator (DDL)"] -.->|"Schema Migrations"| MySQL
  Bank["Bank Verifier Service\n(X-Bank-Key-Id + HMAC-SHA256)"] -->|"HTTPS -> /api/attestations\n& Release Evidence"| Gateway
  Ledger["decision_ledger + ledger_head"] -.->|"Periodic Signed\nExternal Checkpoint"| Checkpoint["External Append-Only\nCheckpoint Store"]
```

---

## 3. Authentication & Session Persistence Architecture

### Decision: Spring Session JDBC (`HttpOnly` Cookie) vs. Token-Based Auth
Selected **Spring Session JDBC** (`spring-session-jdbc` managed by `spring-boot-starter-parent:3.4.3` BOM, Spring Session `3.4.x`) over stateless browser JWTs:
- **Schema Ownership**: `spring.session.jdbc.initialize-schema=never` in all profiles; **Flyway (`V6`) owns `SPRING_SESSION` and `SPRING_SESSION_ATTRIBUTES` exclusively** using the official Spring Session MySQL 8 DDL (`PRIMARY_ID CHAR(36) PK`, `SESSION_ID CHAR(36) UNIQUE`, `PRINCIPAL_NAME VARCHAR(100)`, `EXPIRY_TIME BIGINT`, `ON DELETE CASCADE` on `SPRING_SESSION_ATTRIBUTES`).
- **Creation & Rotation**: On successful login, Spring Security authenticates via `Argon2PasswordEncoder` (Argon2id), rotates the session ID (`changeSessionId()`), and persists the session in `SPRING_SESSION`.
- **Expiration**: Idle timeout (`30m`) and absolute max lifetime (`8h`), cleaned up by Spring Session JDBC's scheduled expired-session purge.
- **Revocation & Invalidation**: Logout deletes the session row; account disablement, password reset, or role change revokes all active sessions via `FindByIndexNameSessionRepository.findByPrincipalName(userId)` → `deleteById(...)`.
- **Cookie Policy**: `HttpOnly=true`, `Secure=true` (in `prod`), `SameSite=Lax`, `Path=/`.
- **CSRF Handling for React SPA**: `CookieCsrfTokenRepository.withHttpOnlyFalse()` + `CsrfTokenRequestAttributeHandler`; React acquires `XSRF-TOKEN` on `GET /api/auth/csrf` (or initial `GET`) and sends `X-XSRF-TOKEN` on state-changing `/api/**` calls. Machine-to-machine `/api/attestations` and bank release-evidence endpoints are CSRF-exempt **only** because they use non-cookie machine authentication (`X-Bank-Key-Id` + `X-Attestation-Signature`), where `X-Bank-Key-Id` never counts as authentication by itself.
- **`HttpOnly` vs. Authenticated XSS**: `HttpOnly` prevents JavaScript from reading the session cookie via `document.cookie`, **but does not stop an in-origin XSS payload** from making authenticated `fetch()` requests using ambient cookies + `XSRF-TOKEN`. Therefore, strict `Content-Security-Policy` (`script-src 'self'`), React auto-escaping, and `X-Content-Type-Options: nosniff` are mandatory.
- **Throttling, Reset, Invitations, MFA**: Progressive lockout after 5 failed logins in 15m; single-use SHA-256 hashed `invitation_tokens` (`48h`) and `password_reset_tokens` (`15m`); TOTP MFA (`mfa_credentials`) required for `SUPER_ADMIN`, `SECURITY_ADMIN`, `REGULATOR_APPROVER`, `INSTITUTION_ADMIN`.

---

## 4. Atomic One-Time `SUPER_ADMIN` Bootstrap

- **No Default Production Passwords**: Never seed a hardcoded `SUPER_ADMIN` password in migrations or `application*.yml`.
- **Guaranteed Lock Row**: `V3_1__institutions_users_bootstrap.sql` inserts `bootstrap_state (id = 1, completed = FALSE)` so row `id = 1` always exists before the application boots.
- **Atomic Concurrency Lock**: `BootstrapService` runs inside `@Transactional` and acquires `SELECT * FROM bootstrap_state WHERE id = 1 FOR UPDATE` (`PESSIMISTIC_WRITE`), gating on `BOOTSTRAP_ENABLED=true`, `users` count `= 0`, and `bootstrap_state.completed = FALSE`. Every concurrent instance locks row `id = 1`, so only one instance can ever provision the initial `SUPER_ADMIN`.
- **Transactional Creation & Activation Lifecycle**: Within that same transaction, `BootstrapService` creates the single `SUPER_ADMIN` row (`status = 'PENDING_ACTIVATION'`, `mfa_enabled = FALSE`), assigns `SUPER_ADMIN` in `user_roles`, stores a `SHA-256` hash of a CSPRNG 32-byte activation token in `invitation_tokens` (`1h` TTL, never logged to normal logs), sets `bootstrap_state.completed = TRUE`, and appends `BOOTSTRAP_SUPER_ADMIN_PROVISIONED` to `security_events`.
- **Activation State Machine & Recovery (`PENDING_ACTIVATION` → `PASSWORD_SET_MFA_PENDING` → `ACTIVE`)**:
  1. `PENDING_ACTIVATION`: Admin submits activation token + new Argon2id password; `invitation_tokens.used_at = NOW()` (single-use consumed) and user transitions to `PASSWORD_SET_MFA_PENDING`. If token expires before this step, recovery requires an offline CLI/DB runbook for that existing `users.id` (`bootstrap_state.completed` remains `TRUE`, preventing a second `SUPER_ADMIN`).
  2. `PASSWORD_SET_MFA_PENDING`: If TOTP enrollment is interrupted here, the activation token cannot be reused. The admin re-authenticates via `POST /api/auth/login` (email + Argon2id password), receiving a restricted `PRE_MFA_SETUP` session authorized **only** for `/api/auth/mfa/enroll` and `/api/auth/mfa/verify` (all admin/business APIs return `403`).
  3. `ACTIVE`: Upon TOTP verification (`mfa_credentials.verified_at = NOW()`, `users.mfa_enabled = TRUE`, `users.status = 'ACTIVE'`), the session rotates (`changeSessionId()`) and full `SUPER_ADMIN` authorities are granted.

---

## 5. Enterprise RBAC, Permissions & Tenant Isolation

### 5.1 Eight-Role Model & Backward-Compatible Mapping
- `SUPER_ADMIN`, `SECURITY_ADMIN`, `INSTITUTION_ADMIN`, `INSTITUTION_USER` (maps legacy `INSTITUTION_USER`), `BANK_VERIFIER` (maps legacy `ATTESTATION_SOURCE`), `REGULATOR_REVIEWER`, `REGULATOR_APPROVER` (maps legacy `REGULATOR_APPROVER`), `AUDITOR` (maps legacy `AUDITOR`).
- `EXTRACTOR_WORKER` remains **internal-only** (no `users` row, no login, no interactive permissions; async sidecar writes draft claims via internal service boundary only).

### 5.2 Complete 8 × 23 Role-Permission Matrix

| Permission | SUPER_ADMIN | SECURITY_ADMIN | INSTITUTION_ADMIN | INSTITUTION_USER | BANK_VERIFIER | REGULATOR_REVIEWER | REGULATOR_APPROVER | AUDITOR |
|---|:---:|:---:|:---:|:---:|:---:|:---:|:---:|:---:|
| `USER_READ` | Y | Y | Y (own inst) | - | - | - | - | - |
| `USER_CREATE` | Y | - | Y (own inst) | - | - | - | - | - |
| `USER_UPDATE` | Y | - | Y (own inst) | - | - | - | - | - |
| `USER_DISABLE` | Y | Y | Y (own inst) | - | - | - | - | - |
| `ROLE_ASSIGN` | Y | - | Y (own inst*) | - | - | - | - | - |
| `INSTITUTION_READ` | Y | Y | Y (own inst) | Y (own inst) | - | Y | Y | Y |
| `INSTITUTION_MANAGE` | Y | - | - | - | - | - | - | - |
| `FDR_CREATE` | - | - | - | Y (own inst) | - | - | - | - |
| `FDR_READ` | - | - | Y (own inst) | Y (own inst) | Y (assigned) | Y | Y | Y |
| `FDR_UPDATE_CLAIM` | - | - | - | Y (own inst) | - | - | - | - |
| `FDR_SUBMIT` | - | - | - | Y (own inst) | - | - | - | - |
| `FDR_VIEW_ATTESTATION` | - | - | Y (own inst) | Y (own inst) | Y (assigned) | Y | Y | Y |
| `BANK_ATTESTATION_SUBMIT` | - | - | - | - | Y | - | - | - |
| `DISCREPANCY_READ` | - | - | Y (own inst) | Y (own inst) | - | Y | Y | Y |
| `DISCREPANCY_REVIEW` | - | - | - | - | - | Y | - | - |
| `RELEASE_REQUEST` | - | - | - | Y (own inst) | - | - | - | - |
| `RELEASE_REVIEW` | - | - | - | - | - | Y | - | - |
| `RELEASE_APPROVE` | - | - | - | - | - | - | Y | - |
| `LEDGER_READ` | - | - | - | - | - | Y | Y | Y |
| `LEDGER_VERIFY` | - | Y | - | - | - | Y | Y | Y |
| `AUDIT_READ` | Y | Y | - | - | - | - | - | Y |
| `SECURITY_EVENT_READ` | Y | Y | - | - | - | - | - | Y |
| `SYSTEM_CONFIG_MANAGE` | Y | Y | - | - | - | - | - | - |

*\*`INSTITUTION_ADMIN` restriction*: May only assign `INSTITUTION_USER` (and `INSTITUTION_ADMIN` if delegated by policy) strictly to users belonging to their own `user_institutions` scope. Self-role-assignment (`targetUserId == actorUserId`) and assigning global/regulator/bank/auditor roles are rejected (`403`) and logged to `security_events`.

### 5.3 Institution ID Consistency & Multi-Tenant Isolation
- **Schema Consistency**: `V1__init.sql` uses `fdr_instruments.institution_id VARCHAR(64) NOT NULL` (institution code). In `V3_1`, `institutions` has `id BIGINT PK AUTO_INCREMENT` and `code VARCHAR(64) UNIQUE NOT NULL`.
- **Existing Record Reconciliation Strategy (SQL + Portable Java Migration before `V4`)**:
  1. `V3_1__institutions_users_bootstrap.sql` (DDL): creates `institutions`, `users`, `bootstrap_state` (seeded with `id = 1, completed = FALSE`), and adds `institution_pk_id BIGINT NULL` to `fdr_instruments`.
  2. `V3_2__ReconcileInstitutions.java` (Flyway Java migration, portable across MySQL 8 and H2 `MODE=MySQL`, transactional):
     - Rejects any `fdr_instruments` row with `NULL` or blank `TRIM(institution_id)`.
     - Detects case-insensitive collisions (`LOWER(TRIM(institution_id))` mapping to `> 1` distinct `TRIM(institution_id)` values) and aborts rather than silently merging two institution codes.
     - Inserts distinct exact `TRIM(institution_id)` codes into `institutions` with `name = CONCAT('PROVISIONAL - ', code)` and `status = 'PROVISIONAL'`.
     - Backfills `fdr_instruments.institution_pk_id` and verifies zero rows have `institution_pk_id IS NULL`.
  3. `V3_3__fdr_institution_fk.sql` (DDL): alters `fdr_instruments.institution_pk_id` to `BIGINT NOT NULL` and adds `CONSTRAINT fk_fdr_institution FOREIGN KEY (institution_pk_id) REFERENCES institutions(id)`. Because MySQL 8 DDL commits implicitly, isolating validation/backfill in `V3_2` ensures `V3_3` never runs if reconciliation fails.
  4. Legacy `fdr_instruments.institution_id` remains read-only for backward compatibility and is targeted for deprecation in `V9+`. All new tables (`user_institutions`, `invitation_tokens`, `document_metadata`, `notification_records`) reference `institutions(id)` as `BIGINT`.
- **ABAC Tenant Enforcement**: `TenantAccessService` resolves `Set<Long> authorizedInstitutionIds` from `user_institutions` for the authenticated session user. Request-supplied `institutionId` is never trusted; cross-tenant access returns `403`/`404` and logs `CROSS_TENANT_ACCESS_ATTEMPT`.

---

## 6. Separation of Duties (SoD) & Bank Identity Provisioning

- **Identity-Based SoD on Release (Transactional)**:
  - Requires **non-null** immutable principal IDs (`requesterId != null && reviewerId != null && approverId != null`, `users.id` `Long`) and verifies each actor's `users.status == ACTIVE` when performing their respective action (`requestRelease`, `reviewRelease`, `decideRelease`) inside a `@Transactional` lock (`PESSIMISTIC_WRITE` / `@Version` on `fdr_instruments`).
  - Enforces all three explicit pairwise inequality checks:
    `!Objects.equals(requesterId, reviewerId) && !Objects.equals(requesterId, approverId) && !Objects.equals(reviewerId, approverId)`
  - Prevents null-ID bypasses, multi-role single-user bypasses, disabled-user actions, and concurrent approval races.
  - Shared human accounts are prohibited; delegated accounts (if ever added) carry distinct `users.id` and obey the same active-status and pairwise checks.
  - Mandatory `release_evidence` must be submitted by a dedicated `BANK_VERIFIER` machine identity (`bank_verifiers.id`), separate from all three human identities and never substituted by regulatory approval.
- **Bank Machine-to-Machine Identity (`bank_verifiers`)**:
  - Each bank integration is provisioned with `bank_code`, `key_id` (`X-Bank-Key-Id`), `hmac_secret_ciphertext`, `status` (`ACTIVE`, `ROTATING`, `REVOKED`), `valid_from`, and `valid_until`.
  - **Authentication Chain**: `X-Bank-Key-Id` never authenticates by itself; `AttestationService` looks up `bank_verifiers` by `key_id`, verifies `status IN ('ACTIVE','ROTATING')` and validity window, verifies `X-Attestation-Signature` (constant-time HMAC-SHA256 over canonical sorted-key JSON), checks `Idempotency-Key` replay, and checks monotonic `as_of_ts` (`409` + ledger log).
  - **Mock Adapter Restriction**: `MockBankAttestationAdapter` is annotated `@Profile({"local", "test"})` and never packaged/active in `prod`.

---

## 7. Table-by-Table Database Privilege Matrix

| Table | `fdr_migrator` | `fdr_app_rw` (Runtime) | `fdr_auditor_ro` | Notes |
|---|:---:|:---:|:---:|---|
| `flyway_schema_history` | `ALL` | `SELECT` | `SELECT` | Schema history protected from app DML |
| `fdr_instruments`, `fdr_claims`, `fdr_discrepancies`, `deadline_alerts` | `ALL` | `SELECT, INSERT, UPDATE` | `SELECT` | No `DELETE` needed |
| `fdr_attestations`, `release_approvals`, `release_evidence` | `ALL` | `SELECT, INSERT` | `SELECT` | Append-only evidence & approvals |
| `decision_ledger` | `ALL` | `SELECT, INSERT` | `SELECT` | **NO `UPDATE`, NO `DELETE`** |
| `ledger_head` | `ALL` | `SELECT, UPDATE` | `SELECT` | Required by `LedgerService` (`SELECT ... FOR UPDATE` + `last_hash` update) |
| `institutions`, `users`, `mfa_credentials` | `ALL` | `SELECT, INSERT, UPDATE` | `SELECT` | Initial bootstrap `INSERT` + account disablement via `status` + TOTP enrollment |
| `bootstrap_state` | `ALL` | `SELECT, UPDATE` | `SELECT` | Row `id = 1` seeded by `V3_1`; `BootstrapService` locks (`SELECT ... FOR UPDATE`) and sets `completed = TRUE` |
| `roles`, `permissions`, `role_permissions` | `ALL` | `SELECT` | `SELECT` | Static/migration-managed RBAC definitions |
| `user_roles`, `user_institutions` | `ALL` | `SELECT, INSERT, UPDATE` | `SELECT` | Initial `SUPER_ADMIN` role assignment + soft-revoke via `revoked_at` (no `DELETE` needed) |
| `SPRING_SESSION`, `SPRING_SESSION_ATTRIBUTES` | `ALL` | `SELECT, INSERT, UPDATE, DELETE` | `—` | Session lifecycle & expired session purge |
| `invitation_tokens`, `password_reset_tokens` | `ALL` | `SELECT, INSERT, UPDATE` | `—` | Consumed via `used_at` (no `DELETE`) |
| `authentication_events`, `security_events` | `ALL` | `SELECT, INSERT` | `SELECT` | Append-only security & auth audit logs |
| `document_metadata`, `notification_records`, `bank_verifiers` | `ALL` | `SELECT, INSERT, UPDATE` | `SELECT` | Soft-revoke keys (`REVOKED`), mark notifications `read_at` |

*(Limitation: Denying `DELETE`/`UPDATE` to `fdr_app_rw` does not prevent a privileged DBA from rewriting `decision_ledger`; external signed checkpointing is planned as a separate enhancement.)*

---

## 8. Forward-Only Migration Proposal (`V3_1`–`V8`)

1. **`V3_1__institutions_users_bootstrap.sql`** (DDL + seed): `institutions` (`id BIGINT PK`, `code VARCHAR(64) UNIQUE`), `users` (`id BIGINT PK`, `email UNIQUE`, `password_hash`, `status`, `failed_login_attempts`, `locked_until`, `mfa_enabled`), `bootstrap_state` (`id INT PK`, `completed BOOLEAN`, `completed_at`, seeded with `id = 1, completed = FALSE`), and `fdr_instruments.institution_pk_id BIGINT NULL`.
2. **`V3_2__ReconcileInstitutions.java`** (Flyway Java migration, DML): validates non-null/non-blank `institution_id`, rejects case-insensitive collisions, seeds `institutions` (`PROVISIONAL - <code>`), and backfills `fdr_instruments.institution_pk_id`.
3. **`V3_3__fdr_institution_fk.sql`** (DDL): enforces `fdr_instruments.institution_pk_id BIGINT NOT NULL` + `FOREIGN KEY (institution_pk_id) REFERENCES institutions(id)`.
2. **`V4__rbac_roles_permissions.sql`**: `roles`, `permissions`, `role_permissions`, `user_roles` (with `revoked_at TIMESTAMP(6) NULL`, `assigned_by BIGINT FK`) + seed 8 roles & 23 permissions.
3. **`V5__user_institutions.sql`**: `user_institutions` (`user_id BIGINT FK`, `institution_id BIGINT FK`, `is_primary`, `revoked_at TIMESTAMP(6) NULL`).
4. **`V6__auth_sessions_tokens_events.sql`**: `SPRING_SESSION`, `SPRING_SESSION_ATTRIBUTES`, `mfa_credentials`, `invitation_tokens` (`institution_id BIGINT NULL FK`), `password_reset_tokens`, `authentication_events`.
5. **`V7__document_metadata_security_events.sql`**: `document_metadata` (`institution_id BIGINT NOT NULL FK -> institutions(id)`, `sha256_digest`, `storage_key UNIQUE`), `security_events`, `bank_verifiers`.
6. **`V8__notifications_and_release_evidence.sql`**: `notification_records` (`institution_id BIGINT NULL FK -> institutions(id)`), `release_evidence` (`instrument_id BIGINT FK`, `bank_verifier_id BIGINT FK -> bank_verifiers(id)`, `evidence_ref`, `payload_digest`).
