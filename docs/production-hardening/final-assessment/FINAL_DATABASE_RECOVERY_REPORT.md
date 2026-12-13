# Final Database & Recovery Report

- **Date:** 2026-12-13
- **Database Engine:** MySQL `8.0.46`
- **Migrations:** Flyway `V1`–`V9` (plus `V10` in preview DB)

## 1. Least-Privilege Separation (`SEC-PRA-02`)
- `fdr_migrator`: Used by Flyway (`FLYWAY_DB_USER`) for schema DDL (`V1`–`V9`).
- `fdr_app_rw`: Used by Hibernate/Spring runtime (`DB_USER`, `ddl-auto: validate`) for application DML only.
- Verified in Sprint 19 against live MySQL `8.0`: `fdr_app_rw` `CREATE TABLE` denied (`ERROR 1142`) and `CREATE USER` denied (`ERROR 1227`).
- Production config verified: `application-prod.yml` enforces `ddl-auto: validate`, `${FLYWAY_DB_USER}`, and `${DB_USER}`.

## 2. Persistent Storage & Backup/Restore (`OPS-PRA-01`)
- `docker-compose.yml` mounts named volume `fdr_mysql_data` at `/var/lib/mysql`.
- Backup & restore automation implemented in `scripts/backup-mysql.{ps1,sh}` and `scripts/restore-mysql.{ps1,sh}`.
- **Backup/Restore Parity:** Verified in PRA-01 and Sprint 20 (`100%` table & row-count parity after restore, `GET /api/ledger/verify` `valid: true`).
- **Operational Targets (Proposed — Business Approval Pending):**
  - **Proposed RPO:** `<= 24h` (daily scheduled `mysqldump` + `--single-transaction`); `<= 15m` once binary-log shipping is enabled.
  - **Proposed RTO:** `<= 30m` for single-node container restore.
  - **Outstanding Gap:** Off-host encrypted backup shipping and formal business/compliance sign-off on RPO/RTO remain pending.
