# Sprint 22 — Complete Eight-Role End-to-End Verification Report

- **Date:** 2026-12-13
- **Branch:** `feature/sprint-18-edge-security` (Sprints 18–21 uncommitted changes preserved; no commit or push performed)
- **Published Baseline:** `v1.0` (`3b5b157`)
- **Live Stack Tested:** Backend `http://localhost:8080` (`SPRING_PROFILES_ACTIVE=local`, `DEMO_AUTH_ENABLED=false`), MySQL `8.0.46` (`fdr-preview-mysql`), Extractor `http://127.0.0.1:8001` (`{"status":"ok"}`), Frontend `http://localhost:5173/`
- **Final Verdict:** **VERIFIED WITH LIMITATIONS** (8/8 roles verified across live post-MFA authentication, session/CSRF security, backend RBAC/ABAC, tenant isolation, SoD, and regression suites; live Chromium browser click-through blocked by missing `DevToolsActivePort` on host Chrome).

---

## 1. Preflight Git & Baseline State

- **Branch:** `feature/sprint-18-edge-security`
- **HEAD:** `3b5b157 chore(release): finalize Claim-Split FDR Ledger v1.0`
- **Migrations Present:** `V1__init.sql` through `V9__machine_evidence_idempotency.sql` (Flyway schema `fdr_ledger` at v10 in preview DB).
- **Authoritative RBAC Source:** `backend/src/main/resources/db/migration/V4__rbac_roles_permissions.sql`, `AuthorizationService.java`, `TenantAccessService.java`, `AuthService.java`.

---

## 2. Isolated Eight-Role Test Fixture Matrix

Two isolated test tenants (`S22-TENANT-A` id=`7`, `S22-TENANT-B` id=`8`) and nine isolated test accounts (`s22.*@test.fdr.local`, password `FdrLedger@2026`) were provisioned in `fdr-preview-mysql` without modifying any existing `@fdr.local` accounts or `INST-001` data:

| # | Role | Isolated Test Account | Tenant Scope | MFA Mandatory | Post-MFA Verified |
|---|---|---|---|---|---|
| 1 | `INSTITUTION_USER` | `s22.instuser.a@test.fdr.local` (and `.b` for Tenant B) | `S22-TENANT-A` (`7`) / `S22-TENANT-B` (`8`) | No | **PASS** |
| 2 | `INSTITUTION_ADMIN` | `s22.instadmin.a@test.fdr.local` | `S22-TENANT-A` (`7`) | **Yes** | **PASS (TOTP enrolled & verified)** |
| 3 | `BANK_VERIFIER` | `s22.bank@test.fdr.local` | `S22-TENANT-A` (`7`) | No | **PASS** |
| 4 | `REGULATOR_REVIEWER` | `s22.reviewer@test.fdr.local` | Global Read | No | **PASS** |
| 5 | `REGULATOR_APPROVER` | `s22.approver@test.fdr.local` | Global Read | **Yes** | **PASS (TOTP + Recovery Code)** |
| 6 | `AUDITOR` | `s22.auditor@test.fdr.local` | Global Read | No | **PASS** |
| 7 | `SUPER_ADMIN` | `s22.superadmin@test.fdr.local` | Platform | **Yes** | **PASS (TOTP enrolled & verified)** |
| 8 | `SECURITY_ADMIN` | `s22.secadmin@test.fdr.local` | Platform | **Yes** | **PASS (TOTP enrolled & verified)** |

---

## 3. Authentication, MFA & Session Security Results

- **Unauthenticated `GET /api/fdrs`:** `401`
- **Role Spoofing (`X-Demo-Role: SUPER_ADMIN`):** `401` (ignored/rejected)
- **Invalid Credentials (`POST /api/auth/login`):** `401`
- **Missing `X-XSRF-TOKEN` on `POST /api/auth/login`:** `403`
- **All 8 Roles:**
  - `HttpOnly` `SESSION` cookie issued on login: **True (8/8)**
  - `POST /api/auth/logout`: `204`, followed by `GET /api/auth/me` -> `401` **(8/8)**
- **All 4 MFA-Mandatory Roles (`INSTITUTION_ADMIN`, `REGULATOR_APPROVER`, `SUPER_ADMIN`, `SECURITY_ADMIN`):**
  - Initial login returned `200` with `preMfaSetupOnly: true`
  - `PRE_MFA_SETUP` blocked `GET /api/fdrs` (`403`) and `GET /api/ledger` (`403`)
  - `POST /api/auth/mfa/enroll` (`200`) + RFC 6238 TOTP `POST /api/auth/mfa/verify` (`200`, `preMfaSetupOnly: false`)
  - Subsequent login without `mfaCode`: `401`
  - Subsequent login with valid TOTP (`INSTITUTION_ADMIN`, `SUPER_ADMIN`, `SECURITY_ADMIN`): `200`, `preMfaSetupOnly: false`
  - Subsequent login with one-time recovery code (`REGULATOR_APPROVER`): `200`, `preMfaSetupOnly: false`

---

## 4. Backend Eight-Role API Permission Matrix (Live HTTP Status Codes)

| Endpoint | `INST_USER` | `INST_ADMIN` | `BANK_VERIFIER` | `REG_REVIEWER` | `REG_APPROVER` | `AUDITOR` | `SUPER_ADMIN` | `SEC_ADMIN` |
|---|---|---|---|---|---|---|---|---|
| `GET /api/fdrs` | `200` | `200` | `200` | `200` | `200` | `200` | `403` | `403` |
| `GET /api/fdrs/{id}` | `200` | `200` | `200` | `200` | `200` | `200` | `403` | `403` |
| `POST /api/fdrs` | `201` | `403` | `403` | `403` | `403` | `403` | `403` | `403` |
| `POST /api/fdrs/{id}/claims` | `201` | `403` | `403` | `403` | `403` | `403` | `403` | `403` |
| `POST /api/fdrs/{id}/release-request` | `200` | `403` | `403` | `403` | `403` | `403` | `403` | `403` |
| `POST /api/fdrs/{id}/release-review` | `403` | `403` | `403` | `409`* | `403` | `403` | `403` | `403` |
| `POST /api/fdrs/{id}/release-decision` | `403` | `403` | `403` | `403` | `409`* | `403` | `403` | `403` |
| `GET /api/ledger` | `403` | `403` | `403` | `200` | `200` | `200` | `403` | `403` |
| `GET /api/ledger/verify` | `403` | `403` | `403` | `200` | `200` | `200` | `403` | `200` |
| `GET /api/bank-verifiers` | `403` | `403` | `403` | `403` | `403` | `200` | `200` | `200` |
| `POST /api/bank-verifiers` | `403` | `403` | `403` | `403` | `403` | `403` | `201` | `201` |
| `POST /api/auth/invitations` (global) | `403` | `403`** | `403` | `403` | `403` | `403` | `201` | `403` |

\* `409` indicates authorized role reached domain lifecycle gate (instrument not yet in `RELEASE_REQUESTED` / missing evidence).  
\*\* `INSTITUTION_ADMIN` invitation scoped to own tenant (`institutionId=7`): `201`; other tenant (`institutionId=8`): `403`; privilege escalation (`SUPER_ADMIN`): `403`.

---

## 5. Frontend Route & Sidebar Guard Matrix (Code-Audited; Live Browser Blocked)

Live browser verification via `chrome_devtools` MCP was **BLOCKED** (`DevToolsActivePort` missing at `C:\Users\Iyyappan E\AppData\Local\Google\Chrome\User Data\DevToolsActivePort`; Playwright not installed). Matrix below is verified from `frontend/src/App.tsx` and `frontend/src/components/layout/AppShell.tsx`:

| Route | `INST_USER` | `INST_ADMIN` | `BANK_VERIFIER` | `REG_REVIEWER` | `REG_APPROVER` | `AUDITOR` | `SUPER_ADMIN` | `SEC_ADMIN` |
|---|---|---|---|---|---|---|---|---|
| `/dashboard` | Allow | Allow | Allow | Allow | Allow | Allow | Allow (**DEF-22-01**) | Allow (**DEF-22-01**) |
| `/fdrs` | Allow (Create) | Allow (Create*) | Allow | Allow | Allow | Allow | Visible (**DEF-22-01**) | Visible (**DEF-22-01**) |
| `/discrepancies` | Allow | Allow | Deny | Allow | Allow | Allow | Deny | Deny |
| `/attestations` | Deny | Deny | Allow | Deny | Deny | Deny | Deny | Deny |
| `/evidence` | Deny | Deny | Allow | Deny | Deny | Deny | Deny | Deny |
| `/reviews` | Deny | Deny | Deny | Allow | Deny | Deny | Deny | Deny |
| `/approvals` | Deny | Deny | Deny | Deny | Allow | Deny | Deny | Deny |
| `/ledger` | Deny | Deny | Deny | Allow | Allow | Allow | Deny | Deny |
| `/admin/verifiers` | Deny | Deny | Deny | Deny | Deny | Allow | Allow | Allow |
| `/admin/users` | Deny | Allow | Deny | Deny | Deny | Deny | Allow | Allow |
| `/profile` | Allow | Allow | Allow | Allow | Allow | Allow | Allow | Allow |

---

## 6. Tenant Isolation Evidence (`S22-TENANT-A` vs `S22-TENANT-B`)

- `s22.instuser.b@test.fdr.local` (`S22-TENANT-B`) `GET /api/fdrs`: `200`, `tenant_a_fdr_leaked_in_tenant_b_list: false`
- Cross-tenant `GET /api/fdrs/{tenantA_id}`: `404`
- Cross-tenant `POST /api/fdrs/{tenantA_id}/claims`: `404`
- Cross-tenant `POST /api/fdrs/{tenantA_id}/release-request`: `404`
- Cross-tenant `POST /api/fdrs` with `institutionId: "S22-TENANT-A"`: `403`

---

## 7. Segregation of Duties (SoD) & Governance Evidence

1. `SUPER_ADMIN` provisioned bank verifier key (`POST /api/bank-verifiers` -> `201`).
2. `INSTITUTION_USER` registered FDR, submitted claim (`201`), signed bank attestation matched (`200`), and requested release (`200`).
3. `REGULATOR_APPROVER` attempting `release-decision` without bank release evidence -> `409` + `RELEASE_BLOCKED` persisted in ledger.
4. `INSTITUTION_USER` attempting `release-review` (same-person / unauthorized role) -> `403`.
5. `REGULATOR_APPROVER` attempting `release-decision` before `REGULATOR_REVIEWER` review -> `409`.
6. `BANK_VERIFIER` submitted release evidence (`POST /api/fdrs/{id}/release-evidence` -> `201`), `REGULATOR_REVIEWER` approved review (`200`), and `REGULATOR_APPROVER` approved final decision (`200`) -> `lifecycleState: "RELEASED"`.
7. Discrepancy blocking: mismatched claim vs attestation (`discrepancy_count: 1`) blocked `release-decision` with `409`.
8. `AUDITOR` verified ledger (`GET /api/ledger/verify` -> `200`, `valid: true`, `RELEASE_BLOCKED` present).

---

## 8. Regression Suite Results

| Suite | Command | Result |
|---|---|---|
| Backend H2 | `cd backend; mvn -B clean test` | **PASS** — `44/44` (`0` failures, `0` errors, `0` skipped) |
| Backend MySQL 8 | `cd backend; mvn -B test -Pmysql-it` | **PASS** — `6/6` (`0` failures, `0` errors, `0` skipped) on MySQL `8.0.46` |
| Extractor Pytest | `cd extractor; .\.venv\Scripts\python.exe -m pytest -v` | **PASS** — `13 passed, 1 warning in 1.54s` |
| Frontend Typecheck & Build | `cd frontend; npm run typecheck; npm run build` | **PASS** — `tsc --noEmit` `0` errors; `vite build` `41` modules (`1.74s`) |
| Browser E2E | `chrome_devtools` MCP | **BLOCKED** — `DevToolsActivePort` missing on host Chrome |

---

## 9. Defect Register

- **`DEF-22-01` (Medium — Frontend/Backend Permission Mismatch on Workspace Load):**
  - **Roles:** `SUPER_ADMIN`, `SECURITY_ADMIN`
  - **Route / Endpoint:** `/dashboard`, `/fdrs` -> `App.tsx` `loadWorkspaceData()` unconditionally calls `GET /api/fdrs`
  - **Expected:** Skip `listInstruments()` and hide `FDR Registry` nav link for roles without `FDR_READ`.
  - **Actual:** Backend enforces `403 Forbidden`, causing `App.tsx` to set `dataError` and show `<ErrorState />`.
  - **Remediation:** Guard `listInstruments()` in `App.tsx` behind `FDR_READ`-capable roles and hide `FDR Registry` in `AppShell.tsx` for `SUPER_ADMIN`/`SECURITY_ADMIN`.

---

## 10. Outstanding Limitations & Final Verdict

- **Outstanding Limitation:** Live Chromium click-through (`chrome_devtools` MCP) could not run because host Chrome remote debugging (`DevToolsActivePort`) was not active.
- **Final Verdict:** **VERIFIED WITH LIMITATIONS**.
