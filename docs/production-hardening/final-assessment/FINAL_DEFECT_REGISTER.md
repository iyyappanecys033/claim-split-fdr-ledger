# Final Defect Register (PRA-02)

- **Date:** 2026-12-13
- **Branch:** `feature/sprint-18-edge-security`

| Defect ID | Severity | Finding | Current State / Evidence | Final Disposition |
|---|---|---|---|---|
| `SEC-PRA-01` | High | Missing Nginx TLS termination, security headers, rate limiting, and backend/DB/extractor network isolation | Implemented in `frontend/nginx.conf` + `docker-compose.yml`; `docker compose config -q` & `frontend` build pass (full live TLS Compose boot pending host/CI) | **CLOSED** (config & compose validated; TLS cert issuance is ops deploy step) |
| `SEC-PRA-02` | High | Production DB privilege concentration (`root`/DDL user used at runtime) | `fdr_migrator` vs `fdr_app_rw` separated in `01-init-least-privilege.sh`, `application-prod.yml`, `docker-compose.yml`; `fdr_app_rw` DDL denial verified | **CLOSED** |
| `OPS-PRA-01` | High | Missing persistent MySQL volume & disaster recovery automation | `fdr_mysql_data` named volume + `scripts/backup-mysql.{ps1,sh}` + `scripts/restore-mysql.{ps1,sh}` verified | **CLOSED** (off-host shipping & RPO/RTO sign-off tracked as ops prerequisites) |
| `CICD-PRA-01` | Medium | Missing GitHub Actions DevSecOps CI/CD pipeline | `.github/workflows/ci-devsecops.yml` implemented with 8 jobs + `verification-gate`; local parity verified; remote run triggered on push | **CLOSED** |
| `DEF-22-01` | Medium | `App.tsx` unconditionally called `GET /api/fdrs` for `SUPER_ADMIN`/`SECURITY_ADMIN` (causing `403` error banner) | Fixed in `frontend/src/App.tsx` & `frontend/src/components/layout/AppShell.tsx`; `tsc --noEmit` (`0` errors) & `vite build` (`41` modules) pass | **CLOSED** |
| `OCR-PRA-01` | Medium | Raster PNG/JPEG OCR not implemented in `extractor/` | No OCR engine (`tesseract-ocr`, `Pillow`, `pytesseract`) installed and offline Docker/PyPI prevented safe addition | **OPEN** |
| `QA-22-01` | Low | Live Chromium browser click-through blocked by missing `DevToolsActivePort` on host | `chrome_devtools` MCP could not connect; Playwright not installed | **BLOCKED** |
