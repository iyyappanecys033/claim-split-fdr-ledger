# Phase 1B.2 — Final Security Edge-Case Closure

**Project:** Claim-Split FDR Ledger (SIH26265)  
**Mode:** DOCUMENTATION-ONLY (Zero code, SQL, dependency, Docker, or config changes)

---

## 1. Separation of Duties (Edge Cases Closed)
- **Non-Null & Active Enforcement**: `FdrService` requires `requesterId != null && reviewerId != null && approverId != null` (immutable `users.id` `Long`) and verifies `users.status == ACTIVE` on `requestRelease`, `reviewRelease`, and `decideRelease` inside `@Transactional` (`PESSIMISTIC_WRITE` / `@Version` on `fdr_instruments`).
- **Pairwise Inequality**: `!Objects.equals(requesterId, reviewerId) && !Objects.equals(requesterId, approverId) && !Objects.equals(reviewerId, approverId)`.
- **Bank Identity**: `release_evidence` is submitted solely by a dedicated `BANK_VERIFIER` machine identity (`bank_verifiers.id`), distinct from all three human actors.
- **Planned Tests (`NOT_STARTED`)**: Null `requesterId`/`reviewerId`/`approverId` (`409`), `req==rev`, `req==app`, `rev==app`, `req==rev==app`, multi-role single user (`409`), disabled user (`401`/`403`), and concurrent approval race.

---

## 2. Bootstrap Activation Lifecycle & Recovery
- **States**: `PENDING_ACTIVATION` → `PASSWORD_SET_MFA_PENDING` → `ACTIVE`.
- **Interrupted After Password Setup (`PASSWORD_SET_MFA_PENDING`)**:
  - `invitation_tokens.used_at` is already marked consumed (`NOW()`), preventing token replay.
  - The incomplete admin re-authenticates via `POST /api/auth/login` (email + Argon2id password) and receives a restricted `PRE_MFA_SETUP` session authorized **only** for `/api/auth/mfa/enroll` and `/api/auth/mfa/verify` (all admin/business endpoints return `403`).
  - Completing TOTP verification sets `mfa_credentials.verified_at`, `users.mfa_enabled = TRUE`, `users.status = 'ACTIVE'`, rotates the session (`changeSessionId()`), and grants full `SUPER_ADMIN` authorities.
- **Interrupted Before Password Setup (`PENDING_ACTIVATION`)**: `bootstrap_state.completed` remains `TRUE` (blocking a second `SUPER_ADMIN`); recovery is via offline CLI/DB token re-issuance for that single `users.id` only.

---

## 3. Flyway Migration Verification Plan
- **Executed Baseline Tests**: `V1__init.sql` and `V2__ledger_head.sql` are verified in `FdrLedgerIntegrationTest` (H2 `MODE=MySQL`, 20 backend tests passed; `mysql-it` `BLOCKED` pending Docker Desktop).
- **Planned Phase 2 Tests (`NOT_STARTED` — Not Yet Executed)**:
  1. `V3_1`: Verifies `institutions`, `users`, `bootstrap_state (id = 1, completed = FALSE)`, and nullable `institution_pk_id` exist.
  2. `V3_2`: Verifies `TRIM(institution_id)` normalization, `PROVISIONAL - <code>` seeding, and `institution_pk_id` backfill.
  3. `V3_2` Rollback: Verifies `NULL`/blank `institution_id` and case-insensitive collisions (`INST-A` + `inst-a`) throw, roll back `V3_2`, and prevent `V3_3`.
  4. `V3_3`: Verifies `institution_pk_id` `NOT NULL` and `fk_fdr_institution` FK enforcement.
  5. `V4`: Verifies 8 roles, 23 permissions, and exact `role_permissions` seed rows.

---

## 4. Final Decision
**READY FOR PHASE 2**
*(Stopped after Phase 1B.2 documentation. Awaiting explicit owner approval to begin Phase 2.)*
