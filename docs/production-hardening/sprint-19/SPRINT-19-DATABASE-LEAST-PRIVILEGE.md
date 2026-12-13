# Sprint 19 — Database Least-Privilege Hardening (`SEC-PRA-02`)

- **Date:** 2026-12-13
- **Branch:** `feature/sprint-18-edge-security`
- **Verdict:** **PASS**

## 1. Database Identity Architecture
- **`fdr_migrator` (Flyway Schema Migration Identity):**
  - `GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER ON fdr_ledger.* TO 'fdr_migrator'@'%'`
  - Used exclusively by `spring.flyway` (`FLYWAY_DB_USER`, `FLYWAY_DB_PASSWORD`, `FLYWAY_DB_URL`).
  - Denied `CREATE USER` (`ERROR 1227`) and `mysql.user` access (`ERROR 1142`).
- **`fdr_app_rw` (Application Runtime Identity):**
  - `GRANT SELECT, INSERT, UPDATE, DELETE ON fdr_ledger.* TO 'fdr_app_rw'@'%'`
  - Used by `spring.datasource` (`DB_USER`, `DB_PASSWORD`, `DB_URL`) for JPA (`ddl-auto: validate`), Spring Session JDBC, and `LedgerService`.
  - Denied `CREATE`, `ALTER`, `DROP` (`ERROR 1142`), `CREATE USER` (`ERROR 1227`), `GRANT` (`ERROR 1044`), and `mysql.user` access (`ERROR 1142`).

## 2. Files Changed
- [application-prod.yml](../../backend/src/main/resources/application-prod.yml) — Added `spring.flyway.url`, `spring.flyway.user`, and `spring.flyway.password`.
- [docker/mysql/init/01-init-least-privilege.sh](../../docker/mysql/init/01-init-least-privilege.sh) — Idempotent MySQL 8 initialization script creating distinct `fdr_migrator` and `fdr_app_rw` accounts from environment variables.
- [docker-compose.yml](../../docker-compose.yml) — Removed `MYSQL_USER`/`MYSQL_PASSWORD` from `mysql` (preventing MySQL entrypoint `ALL PRIVILEGES` auto-grant), mounted init script `:ro`, added `FLYWAY_DB_USER`/`FLYWAY_DB_PASSWORD`.
- [.env.example](../../.env.example) — Added `FLYWAY_DB_USER=fdr_migrator`, `FLYWAY_DB_PASSWORD`, and `DB_USER=fdr_app_rw`.

## 3. Existing Database Migration Procedure (Non-Empty Data Directory)
`/docker-entrypoint-initdb.d/` runs only on an empty data directory. For an existing MySQL 8 database:
1. Inspect existing grants via `SHOW GRANTS FOR '<user>'@'%';`.
2. Create `fdr_migrator` and `fdr_app_rw` with the exact `GRANT` statements in `01-init-least-privilege.sh` using an administrative connection.
3. Update `.env` (`FLYWAY_DB_USER`, `FLYWAY_DB_PASSWORD`, `DB_USER`, `DB_PASSWORD`) and restart `backend`.
4. Verify runtime startup and revoke legacy broad privileges only after verifying `fdr_app_rw` health.

## 4. Verification Evidence
- **SQL Permission Tests (Isolated `mysql:8.0`):** `SHOW GRANTS`, `MIGRATOR_DDL` (`rc=0`), `RUNTIME_POS_DML` (`rc=0`), and all 8 negative admin/DDL checks (`rc=1`, `ERROR 1142`/`1227`/`1044`) passed.
- **Spring Boot `prod` Startup (Isolated `mysql:8.0`):** Flyway (`fdr_migrator`) applied 11 migrations through `v9` (`3.686s`), Hibernate (`fdr_app_rw`, `ddl-auto: validate`) initialized cleanly, and `Tomcat` started on `18081`.
- **Regressions:** `mvn -B test -Pmysql-it` (`6/6`), `mvn -B clean test` (`44/44`), `pytest -v` (`13/13`), `npm run typecheck && npm run build` (`0` errors).
