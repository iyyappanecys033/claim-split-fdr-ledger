#!/bin/sh
set -eu

BACKUP_DIR="${BACKUP_DIR:-./backups}"
MYSQL_HOST="${MYSQL_HOST:-127.0.0.1}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MYSQL_DATABASE="${MYSQL_DATABASE:-fdr_ledger}"
MYSQL_BACKUP_USER="${MYSQL_BACKUP_USER:-root}"
: "${MYSQL_BACKUP_PASSWORD:?MYSQL_BACKUP_PASSWORD must be set}"

mkdir -p "${BACKUP_DIR}"
chmod 700 "${BACKUP_DIR}" 2>/dev/null || true

STAMP="$(date -u +%Y%m%d_%H%M%S)"
OUT_FILE="${BACKUP_DIR}/${MYSQL_DATABASE}_${STAMP}.sql"
META_FILE="${OUT_FILE}.meta.json"

export MYSQL_PWD="${MYSQL_BACKUP_PASSWORD}"
START_TS="$(date +%s)"
mysqldump \
  -h "${MYSQL_HOST}" -P "${MYSQL_PORT}" -u "${MYSQL_BACKUP_USER}" \
  --single-transaction --routines --triggers --events --set-gtid-purged=OFF \
  "${MYSQL_DATABASE}" > "${OUT_FILE}"
END_TS="$(date +%s)"

chmod 600 "${OUT_FILE}" 2>/dev/null || true
SHA256="$(sha256sum "${OUT_FILE}" | awk '{print $1}')"
SIZE_BYTES="$(wc -c < "${OUT_FILE}" | tr -d ' ')"

cat > "${META_FILE}" <<EOF
{
  "database": "${MYSQL_DATABASE}",
  "timestampUtc": "${STAMP}",
  "file": "$(basename "${OUT_FILE}")",
  "sizeBytes": ${SIZE_BYTES},
  "sha256": "${SHA256}",
  "durationSeconds": $((END_TS - START_TS))
}
EOF

echo "BACKUP_OK file=${OUT_FILE} size=${SIZE_BYTES} sha256=${SHA256}"
