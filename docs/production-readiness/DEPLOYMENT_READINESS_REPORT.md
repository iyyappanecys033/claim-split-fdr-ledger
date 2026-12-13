# Deployment, Performance, Operations & CI/CD Summary (PRA-01)

- **Deployment (`docker-compose.yml`, `application-prod.yml`, `frontend/nginx.conf`):**
  - Strong `ProdSecurityValidator` fail-closed checks, `open-in-view=false`, `ddl-auto=validate`, graceful shutdown, internal-only `extractor` network.
  - Gaps: No persistent `mysql` volume in `docker-compose.yml`, `useSSL=false` in JDBC URL, HTTP-only `nginx.conf` without security headers or rate limiting.
- **Performance (`100` concurrent `AUDITOR` API requests, `c=10` on `http://localhost:8080`):**
  - `0` errors, `0.88 s` total, `114.2 RPS`, `p50=58.4 ms`, `p95=353.3 ms`, `p99=374.6 ms` (`k6` not installed; Python `httpx.AsyncClient` used).
- **CI/CD:** `.github/workflows/ci-devsecops.yml` implemented (`CICD-PRA-01` — 8-job DevSecOps pipeline covering frontend, backend H2, MySQL 8 integration, extractor, DB least-privilege gates, secret/config hygiene, Docker builds, and final verification gate); local CI parity verified (`PASS WITH LIMITATIONS` — GitHub-hosted execution pending commit/push).
- **Operations:** `/actuator/health` (`liveness`, `readiness`) exposed; Prometheus metrics and centralized log aggregation not yet configured.
