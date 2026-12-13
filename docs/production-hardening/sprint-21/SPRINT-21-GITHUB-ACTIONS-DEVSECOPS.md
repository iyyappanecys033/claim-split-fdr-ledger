# Sprint 21 — GitHub Actions DevSecOps Implementation (`CICD-PRA-01`)

- **Date:** 2026-12-13
- **Branch:** `feature/sprint-18-edge-security` (uncommitted Sprints 18–21 changes; no commit/push performed)
- **Published Baseline:** `v1.0` (`3b5b157bda9a4281506a35205278b49c1536e899`)
- **Workflow File:** `.github/workflows/ci-devsecops.yml`
- **Sprint Verdict:** **PASS WITH LIMITATIONS**

---

## 1. Executive Summary

Implemented `.github/workflows/ci-devsecops.yml` to close defect **`CICD-PRA-01`** (missing CI/CD automation). The workflow enforces automated build, test, security, database least-privilege, secret hygiene, and Docker image validation across all components (`frontend/`, `backend/`, `extractor/`, `docker/mysql/init/`, `docker-compose.yml`).

Because Sprint 21 explicitly prohibits `git commit`, `git push`, registry image pushes, and GitHub repository setting changes, **GitHub-hosted runner execution has not yet occurred**. All CI-equivalent checks were executed locally where host networking allowed, and full remote execution on `ubuntu-latest` runners remains pending PR/push.

---

## 2. Workflow Architecture & Job Graph

```text
pull_request (main) / push (main, feature/**) / workflow_dispatch
   ├── frontend               (Node 22, npm ci, typecheck, build, npm audit --omit=dev --audit-level=high)
   ├── backend-h2             (Temurin 21, mvn -B clean test, upload surefire artifacts)
   ├── backend-mysql-it       (Temurin 21, Docker MySQL 8 Testcontainers, mvn -B test -Pmysql-it, upload surefire artifacts)
   ├── extractor              (Python 3.11, pip install, pytest -v --junitxml, upload pytest artifact)
   ├── db-security-gates      (MySQL 8.0 service, verifies prod ddl-auto=validate & FLYWAY_DB_USER/DB_USER separation, runs 01-init-least-privilege.sh, tests fdr_migrator DDL pass & fdr_app_rw CREATE TABLE/CREATE USER denial)
   ├── secret-and-config-scan (Rejects tracked .env/.pem/.key/.crt/certs/backups; regex-scans tracked files for private keys / API tokens)
   └── docker-builds          (docker compose config -q with CI placeholder env vars; docker build frontend, backend, extractor without push)
          │
          ▼ (needs all 7 jobs, if: always())
   └── verification-gate      (Fails exit 1 unless every required job result == 'success')
```

### Security & Governance Controls in Workflow
- **Least-Privilege Token:** Top-level `permissions: contents: read`.
- **Concurrency:** `group: ci-${{ github.workflow }}-${{ github.ref }}` with `cancel-in-progress: true`.
- **Timeouts:** Explicit `timeout-minutes` on every job (`10`–`25` min).
- **No Production Secrets Required for CI:** Uses ephemeral CI-only MySQL passwords and synthetic placeholder env vars for `docker compose config -q`. No production credentials, deployment keys, or registry push tokens are referenced.

---

## 3. Local CI Parity Verification Results

| CI Job | Local Command / Check | Result | Notes |
|---|---|---|---|
| YAML Validation | `PyYAML` `yaml.safe_load` on `.github/workflows/ci-devsecops.yml` | **PASS** | All 8 expected jobs parsed cleanly |
| `frontend` | `npm run typecheck; npm run build; npm audit --omit=dev --audit-level=high` | **PASS** | `tsc --noEmit` (`0` errors), `vite build` (`41` modules, `1.67s`), `0` high+ prod vulnerabilities |
| `backend-h2` | `cd backend; mvn -B clean test` | **PASS** | `44/44` tests passed (`0` failures, `0` errors, `0` skipped) |
| `backend-mysql-it` | `cd backend; mvn -B test -Pmysql-it` | **PASS** | `6/6` tests passed on Testcontainers MySQL `8.0.46` with Flyway V1–V9 |
| `extractor` | `cd extractor; .\.venv\Scripts\python.exe -m pytest -v` | **PASS** | `13 passed, 1 warning in 1.44s` |
| `db-security-gates` | Verified `application-prod.yml` (`ddl-auto: validate`, `FLYWAY_DB_USER`, `DB_USER`) + Sprint 19 MySQL `8.0` least-privilege checks | **PASS** | `fdr_app_rw` DDL/user-creation denial verified (`ERROR 1142` / `ERROR 1227`) |
| `secret-and-config-scan` | `git ls-files` sensitive-file check + `git grep` secret regex scan | **PASS** | `TRACKED_SENSITIVE=PASS`, `SECRET_SCAN=PASS` |
| `docker-builds` | `docker compose config -q` + `docker build` (`frontend`, `backend`, `extractor`) | **PARTIAL** | `COMPOSE_CONFIG=PASS` and `fdr-frontend:ci-test` built (`sha256:5b42be93...`). `fdr-backend` and `fdr-extractor` Docker builds failed inside local Docker Desktop VM (`desktop-linux`) due to offline/unreachable PyPI & Maven Central (`No matching distribution found for fastapi>=0.115.12`). |

---

## 4. Negative Pipeline Behavior Checks

1. **Frontend Typecheck Failure:** Running `npx tsc --noEmit` against a temporary scratch file containing a type mismatch (`const x: number = "not-a-number";`) returned `exit code 2` (non-zero, failing the `frontend` job).
2. **Secret Scan Regex Detection:** Testing the CI regex against a synthetic `ghp_<36 chars>` pattern matched (`True`), confirming secret patterns trigger `exit 1`.
3. **Final Verification Gate:** Testing the `verification-gate` loop with one simulated `failure` result among `success` results returned `exit code 1`.
4. **DB Least-Privilege Gate:** Verified in Sprint 19 that `fdr_app_rw` attempting `CREATE TABLE` or `CREATE USER` fails non-zero.

---

## 5. Recommended GitHub Branch Protection Settings

Once `.github/workflows/ci-devsecops.yml` is committed and pushed to GitHub, configure `main` branch protection to require:
1. Pull request before merging (at least 1 approval).
2. Required status checks to pass before merging:
   - `Final CI Verification Gate` (`verification-gate`)
   - (Optionally also individual jobs: `Frontend (Typecheck, Build, Audit)`, `Backend H2 Suite`, `Backend MySQL 8 Integration`, `Extractor (Pytest)`, `DB Least-Privilege & Prod Config Gates`, `Secret & Tracked File Hygiene Scan`, `Docker Image & Compose Validation`).
3. Require branches to be up to date before merging.

---

## 6. Limitations & Next Steps

- **GitHub-Hosted Execution Pending:** Because commit/push is outside Sprint 21 authorization, `.github/workflows/ci-devsecops.yml` has not yet run on GitHub-hosted `ubuntu-latest` runners.
- **Cold-Cache `backend` & `extractor` Docker Builds:** Must be verified on GitHub-hosted `ubuntu-latest` runners where Docker build containers have normal PyPI and Maven Central access.
- **Verdict:** **PASS WITH LIMITATIONS**.
