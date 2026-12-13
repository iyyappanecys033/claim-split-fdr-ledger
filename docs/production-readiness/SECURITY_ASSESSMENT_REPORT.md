# Security Assessment Report (PRA-01)

- **Verified Controls:**
  - `UNAUTH=401`, `SPOOF (X-Demo-Role / X-Actor-Id)=401`, `NO_CSRF=403`, `PRE_MFA=403`.
  - Bounded PDF FlateDecode decompression (`2 MiB` cap, `13/13` extractor tests pass).
  - `npm audit --omit=dev`: `0` runtime vulnerabilities (`0` critical, `0` high, `0` moderate, `0` low).
- **Open Security / Hardening Gaps (Staging-Acceptable, Prod-Required):**
  - `SEC-PRA-01` (**Medium**): `frontend/nginx.conf` lacked CSP, HSTS, `X-Content-Type-Options`, `X-Frame-Options`, TLS termination, and rate limiting. -> **RESOLVED (Sprint 18, Staging-Verified)** in `frontend/nginx.conf`, `docker-compose.yml`, and `application-prod.yml` (production CA-signed certificates still required at deploy time).
  - `SEC-PRA-02` (**Medium**): `application-prod.yml` ran `spring.flyway.enabled: true` under runtime `${DB_USER}` rather than separate `fdr_migrator` (DDL) vs `fdr_app_rw` (DML-only) DB credentials. -> **RESOLVED (Sprint 19)** in `application-prod.yml`, `docker/mysql/init/01-init-least-privilege.sh`, `docker-compose.yml`, and `.env.example` (verified on isolated `mysql:8.0` with `SHOW GRANTS`, negative DDL tests, and `prod` startup).
