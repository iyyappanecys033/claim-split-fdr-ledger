# Final Hardening Execution Report

- **Project:** Claim-Split FDR Ledger
- **Baseline Release:** `v1.0` (`3b5b157bda9a4281506a35205278b49c1536e899`)
- **Feature Branch:** `feature/sprint-18-edge-security`
- **Assessment Date:** 2026-12-13
- **Overall Classification:** **APPROVED FOR CONTROLLED STAGING** (Not ready for unrestricted production — see `FINAL_PRODUCTION_READINESS_ASSESSMENT_PRA02.md`)

## 1. Executive Summary
Across Sprints 18–22 and this final consolidation pass, the Claim-Split FDR Ledger hardened:
1. **Edge & TLS (`SEC-PRA-01`):** Added HTTPS/TLS 1.2–1.3 termination, HTTP→HTTPS redirect, HSTS, CSP, `X-Frame-Options: DENY`, `nosniff`, and auth/API rate limiting in `frontend/nginx.conf` and `docker-compose.yml` (internal-only `mysql`, `extractor`, and `backend` networks; only `frontend` publishes `80`/`443`).
2. **Database Least Privilege (`SEC-PRA-02`):** Separated `fdr_migrator` (Flyway DDL) from `fdr_app_rw` (runtime DML) in `docker/mysql/init/01-init-least-privilege.sh`, `application-prod.yml`, and `docker-compose.yml`.
3. **Persistent Storage & Disaster Recovery (`OPS-PRA-01`):** Added named MySQL volume `fdr_mysql_data` and cross-platform backup/restore scripts (`scripts/backup-mysql.{ps1,sh}`, `scripts/restore-mysql.{ps1,sh}`).
4. **DevSecOps CI/CD (`CICD-PRA-01`):** Added `.github/workflows/ci-devsecops.yml` (8-job pipeline with `verification-gate`).
5. **Eight-Role Security & DEF-22-01 Remediation:** Verified all 8 roles across real authentication, TOTP MFA enrollment/challenge/recovery, RBAC, ABAC, tenant isolation, SoD, and ledger integrity; fixed `DEF-22-01` in `frontend/src/App.tsx` and `frontend/src/components/layout/AppShell.tsx` so roles without `FDR_READ` (`SUPER_ADMIN`, `SECURITY_ADMIN`) no longer trigger background `GET /api/fdrs` `403` errors.
6. **Raster OCR (`OCR-PRA-01`):** Assessed `extractor/`; no OCR engine (`tesseract-ocr`, `Pillow`, `pytesseract`) is installed and offline Docker/PyPI prevented safe installation. Kept **OPEN** rather than introducing an unsafe implementation.
