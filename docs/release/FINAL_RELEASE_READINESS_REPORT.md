# Final Release Readiness Report — Claim-Split FDR Ledger v1.0

- **Release Date:** 2026-12-13
- **Branch:** `main`
- **Final Verdict:** **RELEASE VERIFIED WITH LIMITATIONS** (all mandatory technical release gates pass; documented scope limitations below)

## 1. Architecture Verified
- **Frontend:** React 19, TypeScript 5.7.3, Vite 6.4.6, Tailwind CSS 4 (12 workspace routes + 4 auth tabs + `PRE_MFA_SETUP` enrollment).
- **Backend:** Java 25 runtime / Maven target Java 21, Spring Boot 3.4.3, Spring Security, Spring Session JDBC, Flyway (`V1`–`V9`), MySQL 8.0.
- **Extractor:** Python 3.14.7, FastAPI, bounded `2 MiB` FlateDecode decompression, isolated from MySQL.

## 2. Mandatory Technical Gate Evidence
| Suite | Command | Result |
|---|---|---|
| Backend MySQL 8 | `mvn -B test -Pmysql-it` | **`6/6` passed** (`0` failures, `0` errors, MySQL `8.0.46`, Flyway V1–V9) |
| Backend H2 | `mvn -B clean test` | **`44/44` passed** (`0` failures, `0` errors) |
| Extractor | `pytest -v` | **`13/13` passed** (includes `PDF-SEC-01`..`PDF-SEC-10`) |
| Frontend | `npm run typecheck && npm run build` | **`0` TS errors**, `41 modules transformed` |
| Live Browser & Security | Chromium CDP + `httpx` | `0` console errors; `UNAUTH=401`, `SPOOF=401`, `NO_CSRF=403`, `PRE_MFA=403` |

## 3. Production Transaction-Boundary Remediation
- `FdrService.reviewRelease` and `FdrService.decideRelease` refactored to use `TransactionTemplate` (`TX1`) with `ReleaseBlockedException` so `TX1` rolls back and releases the InnoDB `X` lock on `fdr_instruments(id)` before `recordReleaseBlockedAfterRollback` synchronously commits `RELEASE_BLOCKED` (`REQUIRES_NEW`) and `SOD_VIOLATION` audit events.

## 4. Known Limitations
- Raster OCR (Tesseract/Vision) is not implemented for PNG/JPEG scans; `UploadValidator` enforces magic bytes and the extractor handles text-stream/FlateDecode PDFs and deterministic text fallback.
- Local seed `V10__seed_rbac_users.sql` seeds 6 of 8 roles (`INSTITUTION_ADMIN` and `SECURITY_ADMIN` have no seeded accounts; `REGULATOR_APPROVER` and `SUPER_ADMIN` stop at `PRE_MFA_SETUP` until TOTP enrollment).
