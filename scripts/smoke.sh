#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
HMAC_SECRET="${ATTESTATION_HMAC_SECRET:?Set ATTESTATION_HMAC_SECRET}"
SMOKE_REF="SMOKE-$(date +%s)"

echo "1. Checking /actuator/health..."
curl -fsS "${BASE_URL}/actuator/health" | grep -q '"UP"'

echo "2. Registering instrument ${SMOKE_REF}..."
REG_STATUS=$(curl -sS -o /tmp/smoke_reg.json -w "%{http_code}" -X POST "${BASE_URL}/api/fdrs" \
  -H "Content-Type: application/json" \
  -H "X-Demo-Role: INSTITUTION_USER" \
  -H "X-Actor-Id: smoke-runner" \
  -d "{\"institutionId\":\"SMOKE-INST\",\"fdrRefNo\":\"${SMOKE_REF}\"}")
test "${REG_STATUS}" = "201"
INST_ID=$(python3 -c "import json; print(json.load(open('/tmp/smoke_reg.json'))['id'])")

CANONICAL="{\"amountPaise\":500000,\"asOfTs\":\"2026-12-10T10:00:00Z\",\"attestedStatus\":\"ACTIVE\",\"bankCode\":\"HDFC\",\"instrumentId\":${INST_ID},\"issueDate\":\"2026-01-10\",\"maturityDate\":\"2027-06-10\"}"
SIG=$(printf '%s' "${CANONICAL}" | openssl dgst -sha256 -hmac "${HMAC_SECRET}" | awk '{print $NF}')
IDEM_KEY="smoke-idem-${SMOKE_REF}"

echo "3. Sending bad HMAC (expect 401)..."
BAD_STATUS=$(curl -sS -o /dev/null -w "%{http_code}" -X POST "${BASE_URL}/api/attestations" \
  -H "Content-Type: application/json" \
  -H "X-Attestation-Signature: 0000deadbeef" \
  -H "Idempotency-Key: ${IDEM_KEY}-bad" \
  -d "${CANONICAL}")
test "${BAD_STATUS}" = "401"

echo "4. Sending valid signed attestation (expect 200)..."
OK_STATUS=$(curl -sS -o /tmp/smoke_att.json -w "%{http_code}" -X POST "${BASE_URL}/api/attestations" \
  -H "Content-Type: application/json" \
  -H "X-Attestation-Signature: ${SIG}" \
  -H "Idempotency-Key: ${IDEM_KEY}" \
  -d "${CANONICAL}")
test "${OK_STATUS}" = "200"

echo "5. Replaying duplicate Idempotency-Key (expect idempotentReplay=true)..."
REPLAY_FLAG=$(curl -sS -X POST "${BASE_URL}/api/attestations" \
  -H "Content-Type: application/json" \
  -H "X-Attestation-Signature: ${SIG}" \
  -H "Idempotency-Key: ${IDEM_KEY}" \
  -d "${CANONICAL}" | python3 -c "import json,sys; print(json.load(sys.stdin)['idempotentReplay'])")
test "${REPLAY_FLAG}" = "True"

echo "6. Sending stale as_of_ts (expect 409)..."
STALE_CANON="{\"amountPaise\":500000,\"asOfTs\":\"2026-12-09T10:00:00Z\",\"attestedStatus\":\"ACTIVE\",\"bankCode\":\"HDFC\",\"instrumentId\":${INST_ID},\"issueDate\":\"2026-01-10\",\"maturityDate\":\"2027-06-10\"}"
STALE_SIG=$(printf '%s' "${STALE_CANON}" | openssl dgst -sha256 -hmac "${HMAC_SECRET}" | awk '{print $NF}')
STALE_STATUS=$(curl -sS -o /dev/null -w "%{http_code}" -X POST "${BASE_URL}/api/attestations" \
  -H "Content-Type: application/json" \
  -H "X-Attestation-Signature: ${STALE_SIG}" \
  -H "Idempotency-Key: ${IDEM_KEY}-stale" \
  -d "${STALE_CANON}")
test "${STALE_STATUS}" = "409"

echo "7. Verifying decision ledger hash chain..."
VALID_FLAG=$(curl -fsS "${BASE_URL}/api/ledger/verify" | python3 -c "import json,sys; print(json.load(sys.stdin)['valid'])")
test "${VALID_FLAG}" = "True"

echo "Smoke suite passed for ${SMOKE_REF} (instrument id=${INST_ID})."
