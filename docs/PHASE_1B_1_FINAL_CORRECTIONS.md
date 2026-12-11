# Phase 1B.1 — Final Architecture Corrections

**Project:** Claim-Split FDR Ledger (SIH26265)  
**Mode:** STRICT DOCUMENTATION-ONLY  
**Invariant Status:** `V1__init.sql` and `V2__ledger_head.sql` remain untouched; zero source/SQL/config files modified.

---

## 1. Corrections Applied

### 1.1 Institution Migration Correctness (`V3_1` → `V3_2` → `V3_3` before `V4`)
- **SQL vs. Java Migration Split**:
  - `V3_1__institutions_users_bootstrap.sql` (DDL + seed): creates `institutions`, `users`, `bootstrap_state` (seeded with `id = 1, completed = FALSE`), and adds nullable `fdr_instruments.institution_pk_id BIGINT NULL`.
  - `V3_2__ReconcileInstitutions.java` (versioned Flyway Java migration, portable across MySQL 8 and H2 `MODE=MySQL`): trims `institution_id` (`TRIM(institution_id)`), rejects `NULL`/blank codes, rejects case-insensitive collisions (`LOWER(TRIM(institution_id))` mapping to `> 1` distinct trimmed values — never silently merging two codes), seeds `institutions` (`PROVISIONAL - <code>`, `status = 'PROVISIONAL'`), backfills `institution_pk_id`, and asserts `0` rows have `institution_pk_id IS NULL`.
  - `V3_3__fdr_institution_fk.sql` (DDL): enforces `MODIFY COLUMN institution_pk_id BIGINT NOT NULL` and `ADD CONSTRAINT fk_fdr_institution FOREIGN KEY (institution_pk_id) REFERENCES institutions(id)`.
- **MySQL 8 Atomicity**: Because MySQL 8 DDL causes implicit commits, isolating DML validation/backfill in `V3_2` guarantees `V3_2` rolls back cleanly on failure and `V3_3` never executes with unmatched rows.

### 1.2 Complete Runtime Database Privileges (`fdr_app_rw`)
Explicitly accounted for every bootstrap and runtime table with minimum permissions:
- `bootstrap_state`: `SELECT, UPDATE` (lock row `id = 1` and set `completed = TRUE`).
- `users`: `SELECT, INSERT, UPDATE` (initial `SUPER_ADMIN` insert, login throttling, password/MFA updates, disablement).
- `user_roles`, `user_institutions`: `SELECT, INSERT, UPDATE` (initial role assignment + soft-revoke via `revoked_at`).
- `mfa_credentials`: `SELECT, INSERT, UPDATE` (TOTP enrollment and verification).
- `security_events`, `authentication_events`, `decision_ledger`: `SELECT, INSERT` ONLY (no `UPDATE`, no `DELETE`).
- `ledger_head`: `SELECT, UPDATE` (for `LedgerService` `SELECT ... FOR UPDATE` and `last_hash` update).
- `SPRING_SESSION`, `SPRING_SESSION_ATTRIBUTES`: `SELECT, INSERT, UPDATE, DELETE` (Spring Session JDBC lifecycle & purge).
- `invitation_tokens`, `password_reset_tokens`: `SELECT, INSERT, UPDATE` (consumed via `used_at`).
- **MySQL 8 Denial/Success Tests**: Verify `fdr_app_rw` gets `ERROR 1142` on `CREATE`, `ALTER`, `DELETE FROM decision_ledger`, `UPDATE decision_ledger`, and `DELETE FROM security_events`, while `BootstrapService`, `LedgerService`, and `SPRING_SESSION` succeed; verify `fdr_auditor_ro` fails on any `INSERT`/`UPDATE`/`DELETE`.

### 1.3 Atomic Bootstrap Guarantees
- `V3_1` guarantees `bootstrap_state (id = 1, completed = FALSE)` exists before boot.
- Every concurrent `BootstrapService` call locks `SELECT * FROM bootstrap_state WHERE id = 1 FOR UPDATE` (`PESSIMISTIC_WRITE`) in a single `@Transactional` block.
- Initial `SUPER_ADMIN` (`status = 'PENDING_ACTIVATION'`, `mfa_enabled = FALSE`), `user_roles`, `SHA-256` hashed `invitation_tokens` (`1h` TTL), `bootstrap_state.completed = TRUE`, and `BOOTSTRAP_SUPER_ADMIN_PROVISIONED` in `security_events` commit atomically.
- **Failure Before vs. After TOTP**: Failure before activation leaves `completed = TRUE` (blocking a second `SUPER_ADMIN`) and recovers only via offline CLI/DB token re-issuance for that single `PENDING_ACTIVATION` user (no HTTP reset endpoint); failure after password set but before TOTP verification keeps `mfa_enabled = FALSE`, blocking admin endpoints until TOTP enrollment finishes.

### 1.4 Pairwise Separation-of-Duties (SoD) Enforcement
Replaced chained inequality with explicit pairwise `Long` comparisons on immutable `users.id`:
```java
!Objects.equals(requesterId, reviewerId)
    && !Objects.equals(requesterId, approverId)
    && !Objects.equals(reviewerId, approverId)
```
Applied inside `@Transactional` with `PESSIMISTIC_WRITE` / `@Version` on `fdr_instruments`, keeping `bank_verifiers.id` separate from all three human identities, with required tests for `req==rev`, `req==app`, `rev==app`, `req==rev==app`, multi-role single user, and disabled user (`status != 'ACTIVE'`).

---

## 2. Decision & Remaining Unverified Assumptions

- **Decision**: **READY FOR PHASE 2**
- **Remaining Unverified Assumptions (to be verified in Phase 2+ tests)**:
  1. `spring-session-jdbc` (`3.4.x`) MySQL 8 DDL compatibility with H2 `MODE=MySQL` in `V6` (`BLOB` / `ON DELETE CASCADE`).
  2. Real MySQL 8 execution of `mvn -B test -Pmysql-it` (`T-14`) and `fdr_app_rw` privilege denial tests once Docker Desktop is running.
  3. External ledger checkpoint target (Phase 8/13), malware scanning choice (Phase 7/13), and notification channels (Phase 6/13).
