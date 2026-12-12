# Deployment Runbook — Claim-Split FDR Ledger (SIH26265)

## 1. Environment & Secrets
Copy `.env.example` to `.env` (never commit `.env`):
```bash
cp .env.example .env
openssl rand -hex 32   # paste into ATTESTATION_HMAC_SECRET
openssl rand -base64 32 # paste into MFA_ENCRYPTION_KEY_B64
```
Required variables in `prod`:
- `DB_URL`, `DB_USER`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`
- `ATTESTATION_HMAC_SECRET` (>= 32 bytes; `ProdSecurityValidator` fails startup on weak/dev values)
- `MFA_ENCRYPTION_KEY_B64` (base64-encoded 32-byte AES-256-GCM key for TOTP & bank verifier secrets)
- `EXTRACTOR_BASE_URL` (`http://extractor:8001` on internal Docker network)
- `CORS_ALLOWED_ORIGINS` (e.g. `https://fdr.example.org`)
- `DEMO_AUTH_ENABLED` (`false` in prod; header auth is demo-only, not SSO/JWT; set `true` only for staged demos)
- `VITE_DEMO_MODE` (`false` in prod to hide fault-injection controls)

## 2. Build & Start
```bash
docker compose --env-file .env up -d --build
```
- `extractor` runs on the internal Docker network only (no host port published) with `PARSER_MODE=pdf_text`.
- `frontend` serves static `dist/` via non-root Nginx on port `80` and proxies `/api/` to `backend:8080`.
- Terminate TLS at an upstream reverse proxy / load balancer in front of `frontend`.

## 3. MySQL 8 Integration Tests
Once Docker is running:
```bash
cd backend && mvn test -Pmysql-it
```

## 4. Smoke Test
For a staged demo (`DEMO_AUTH_ENABLED=true`):
```bash
BASE_URL=http://localhost:8080 ATTESTATION_HMAC_SECRET=<your-secret> bash scripts/smoke.sh
```
Smoke instruments are tagged with `SMOKE-*` for easy identification.

## 5. Rollback Rule
Flyway migrations (`V1`–`V9`) are **forward-only**. Before rolling back the backend image across a schema change, take and restore a MySQL snapshot rather than running down-migrations.

## 6. Evaluation Note (`eval/`)
`eval/run_eval.py` runs `B1_CRUD` and `B2_NO_IDEM_MONOTONIC` as **simulated** baselines in Python; `p95_write_ms` reflects in-memory Python loop timing, not MySQL network I/O.
