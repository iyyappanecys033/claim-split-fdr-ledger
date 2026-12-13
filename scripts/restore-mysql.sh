#!/bin/sh
set -eu

BACKUP_FILE="${1:?Usage: restore-mysql.sh <backup.sql>}"
TARGET_DB="${TARGET_DB:-fdr_ledger_restore_verify}"
MYSQL_HOST="${MYSQL_HOST:-127.0.0.1}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MYSQL_ADMIN_USER="${MYSQL_ADMIN_USER:-root}"
: "${MYSQL_ADMIN_PASSWORD:?MYSQL_ADMIN_PASSWORD must be set}"

if [ "${TARGET_DB}" = "fdr_ledger" ] && [ "${FORCE_OVERWRITE_PRIMARY:-false}" != "true" ]; then
  echo "ERROR: Refusing to overwrite primary fdr_ledger without FORCE_OVERWRITE_PRIMARY=true" >&2
  exit 1
fi

export MYSQL_PWD="${MYSQL_ADMIN_PASSWORD}"
mysql -h "${MYSQL_HOST}" -P "${MYSQL_PORT}" -u "${MYSQL_ADMIN_USER}" -e "CREATE DATABASE IF NOT EXISTS \`${TARGET_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
mysql -h "${MYSQL_HOST}" -P "${MYSQL_PORT}" -u "${MYSQL_ADMIN_USER}" "${TARGET_DB}" < "${BACKUP_FILE}"

mysql -h "${MYSQL_HOST}" -P "${MYSQL_PORT}" -u "${MYSQL_ADMIN_USER}" -N -B "${TARGET_DB}" -e "
  SELECT 'flyway_ok', COUNT(*) FROM flyway_schema_history WHERE success=1;
  SELECT 'instruments', COUNT(*) FROM fdr_instruments;
  SELECT 'claims', COUNT(*) FROM fdr_claims;
  SELECT 'attestations', COUNT(*) FROM fdr_attestations;
  SELECT 'ledger', COUNT(*) FROM decision_ledger;
  SELECT 'users', COUNT(*) FROM users;
  SELECT 'roles', COUNT(*) FROM roles;
"
