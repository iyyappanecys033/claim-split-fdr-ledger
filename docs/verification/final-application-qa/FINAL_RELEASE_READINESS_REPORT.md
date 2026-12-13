# Final Release Readiness & QA Summary — Claim-Split FDR Ledger

- **Date:** 2026-12-13
- **Git Baseline:** Branch `main`, HEAD `f4a96c4` (uncommitted UI/UX & QA verification state; no commits or pushes performed)
- **Final Verdict:** **VERIFIED WITH LIMITATIONS**

## 1. Environment & Regression Summary
- **Frontend (`http://localhost:5173/`):** React 19, TypeScript 5.7.3, Vite 6.4.6, Tailwind CSS 4. `npm run typecheck` (`0` errors) and `npm run build` (`41 modules transformed`, `1.43s`) passed.
- **Backend (`http://localhost:8080`):** Java 25 runtime / Maven target Java 21, Spring Boot 3.4.3. `mvn -B clean test` (H2 `MODE=MySQL`) passed **`44/44`** tests (`0` failures, `0` errors, `0` skipped).
- **Extractor (`http://127.0.0.1:8001`):** Python 3.14.7, FastAPI. `pytest -v` passed **`4/4`** tests.
- **MySQL 8 Testcontainers (`mvn -B test -Pmysql-it`):** **FAILED / BLOCKED** — Docker Engine `29.7.2` requires API `>= 1.40` while Testcontainers `1.20.5` defaults below `1.40` (`BadRequestException 400`). With diagnostic `-DargLine=-Dapi.version=1.44`, MySQL `8.0` booted and applied Flyway V1–V9, then `FdrLedgerIntegrationTest` failed `6/6` (`403`) because `application-mysql-it.yml` omits `fdr.auth.demo-enabled: true`.

## 2. Role Coverage Summary
- **Verified Post-Login (Chromium + Live API):** `INSTITUTION_USER`, `BANK_VERIFIER`, `REGULATOR_REVIEWER`, `AUDITOR`.
- **Blocked at Mandatory MFA Gate (`PRE_MFA_SETUP`):** `REGULATOR_APPROVER` (`approver@fdr.local`), `SUPER_ADMIN` (`admin@fdr.local`) — `GET /api/fdrs` returns `403` until TOTP enrollment (primary DB preserved read-only).
- **Blocked (No Seeded Account in `V10__seed_rbac_users.sql`):** `INSTITUTION_ADMIN`, `SECURITY_ADMIN`.

## 3. Performance & Latency Measurements (Live Localhost)
- `GET /api/auth/me`: `200` (`17.0 ms`)
- `GET /api/fdrs`: `200` (`20.9 ms`)
- `GET /api/fdrs/4`: `200` (`23.6 ms`)
- `GET /api/ledger`: `200` (`27.4 ms`)
- `GET /api/ledger/verify`: `200` (`20.8 ms`)
- Browser `domContentLoaded`: `77 ms`, `loadEvent`: `78 ms`, `29` resources.
