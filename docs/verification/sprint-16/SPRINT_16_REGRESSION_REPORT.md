# Sprint 16 — Regression Report

- **Extractor (`cd extractor; .\.venv\Scripts\python.exe -m pytest -v`):** **`13 passed, 1 warning in 1.14s`** (baseline `4/4` + `9` new PDF decompression security tests).
- **Backend H2 (`cd backend; mvn -B clean test`):** **`Tests run: 44, Failures: 0, Errors: 0, Skipped: 0`** (`BUILD SUCCESS`, `1m7s`) — matches `44/44` baseline.
- **Backend MySQL (`cd backend; mvn -B test -Pmysql-it`):** **FAILED** (`Tests run: 18, Failures: 0, Errors: 13, Skipped: 0`; `5/6` passed in `FdrLedgerIntegrationTest`, `1` MySQL lock wait timeout, `12` H2-hardcoded tests rejected by `ContainerDatabaseDriver`).
- **Frontend (`cd frontend; npm run typecheck; npm run build`):** `tsc --noEmit` (`0` errors) and `vite build` (`41 modules transformed`, `1.75s`) — **PASS**.
- **Live Security Regression (`http://localhost:8080`):** `UNAUTH=401`, `SPOOF (X-Demo-Role/X-Actor-Id)=401`, `NO_CSRF=403`, `PRE_MFA=403` — **PASS**.
