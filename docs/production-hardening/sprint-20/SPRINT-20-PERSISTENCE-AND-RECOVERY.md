# Sprint 20 — MySQL Persistent Storage & Disaster Recovery (`OPS-PRA-01`)

- **Date:** 2026-12-13
- **Branch:** `feature/sprint-18-edge-security`
- **Verdict:** **PASS**

## 1. Storage Architecture
- **Previous:** `docker-compose.yml` mounted only `./docker/mysql/init:/docker-entrypoint-initdb.d:ro`, leaving `/var/lib/mysql` on an anonymous Docker volume.
- **New:** Declared top-level named volume `fdr_mysql_data` and mounted `fdr_mysql_data:/var/lib/mysql` on `mysql` (`internal` network only, no host port).

## 2. Backup & Restore Procedures
- **Backup (`scripts/backup-mysql.sh`, `scripts/backup-mysql.ps1`):** Uses `MYSQL_PWD` (never CLI password arguments) + `mysqldump --single-transaction --routines --triggers --events --set-gtid-purged=OFF` into `./backups/<db>_<utc>.sql` with `.meta.json` SHA-256 checksum and byte size.
- **Restore (`scripts/restore-mysql.sh`, `scripts/restore-mysql.ps1`):** Restores into an isolated target database (`fdr_ledger_restore_verify`, refusing to overwrite primary `fdr_ledger` unless explicitly forced) and verifies Flyway + domain table counts.
- **Proposed Recovery Objectives (Targets, pending formal business sign-off):**
  - Proposed RPO: `<= 24 hours` (daily automated `mysqldump` + off-host encrypted copy; `<= 15 minutes` if MySQL binary-log shipping is enabled).
  - Proposed RTO: `<= 30 minutes` for container recreation + dump restore.
  - Measured Timings (local `fdr_ledger`): Backup `2,924 ms` (`85,179` bytes), Restore `2,502 ms`, `100%` count parity (`12` flyway rows, `5` instruments, `3` claims, `2` ledger rows, `6` users, `8` roles).

## 3. Persistence Verification Evidence
- **Test A (Container Restart):** `TEST_A_RESTART=BEFORE_RESTART` (`_s20_persist` row preserved across `docker restart`).
- **Test B (Container Recreation):** `TEST_B_RECREATE=BEFORE_RESTART` (`docker rm -f` + new container on `fdr_sprint20_test_vol` preserved both data and Sprint 19 `fdr_app_rw` grants).
- **Test D (Backup & Restore Parity):** `BACKUP_OK` (`sha256=e79291bb9779272baf63b797fb545503a06e185b583cf470117ef86dc6389789`) -> `RESTORE_OK target=fdr_ledger_restore_verify counts=[12 5 3 0 2 6 8]`.

## 4. Regression Results
- `mvn -B test -Pmysql-it`: `6/6` passed (`2m19s`, MySQL `8.0.46`).
- `mvn -B clean test`: `44/44` passed.
- `pytest -v`: `13/13` passed (`7.03s`).
- `npm run typecheck && npm run build`: `0` errors (`9.19s`).
