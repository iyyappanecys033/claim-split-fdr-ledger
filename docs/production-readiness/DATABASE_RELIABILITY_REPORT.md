# Database Reliability Report (PRA-01)

- **MySQL 8 Integration (`mvn -B test -Pmysql-it`):** `6/6` passed on MySQL `8.0.46`, Flyway V1–V9, including `RELEASE_BLOCKED` persistence after `TX1` rollback and concurrent `ledger_head` `PESSIMISTIC_WRITE` serialization.
- **Backup & Restore Verification (`mysqldump` -> `fdr_ledger_pra_restore_test` -> `DROP DATABASE`):**
  - Dump time: `903 ms` (`168,368` bytes)
  - Restore time: `2,162 ms`
  - Record parity: `fdr_instruments=5`, `decision_ledger=2`, `users=6`, `MAX(flyway_schema_history.version)=9` matched 100%.
- **Gaps:** Business-approved RPO/RTO targets are proposed in `SPRINT-20-PERSISTENCE-AND-RECOVERY.md` pending formal business sign-off; named volume `fdr_mysql_data` is now configured in `docker-compose.yml` (`OPS-PRA-01` **RESOLVED**).
