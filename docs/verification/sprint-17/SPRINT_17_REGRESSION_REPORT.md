# Sprint 17 — Regression Report (Post-Remediation)

- **Backend MySQL (`cd backend; mvn -B test -Pmysql-it`):** **`Tests run: 6, Failures: 0, Errors: 0, Skipped: 0`** (`BUILD SUCCESS`, `1m40s`, MySQL `8.0.46`, Flyway V1–V9).
- **Backend H2 (`cd backend; mvn -B clean test`):** **`Tests run: 44, Failures: 0, Errors: 0, Skipped: 0`** (`BUILD SUCCESS`, `1m9s`).
- **Extractor (`cd extractor; .\.venv\Scripts\python.exe -m pytest -v`):** **`13 passed, 1 warning in 2.16s`**.
- **Frontend (`cd frontend; npm run typecheck; npm run build`):** `tsc --noEmit` (`0` errors) and `vite build` (`41 modules transformed`, `6.34s`).
