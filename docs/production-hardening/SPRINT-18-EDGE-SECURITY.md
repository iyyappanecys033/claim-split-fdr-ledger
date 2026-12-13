# Sprint 18 — Production Edge Security Hardening (`SEC-PRA-01`)

- **Date:** 2026-12-13
- **Branch:** `feature/sprint-18-edge-security` (branched from `main` @ `3b5b157`)
- **Verdict:** **PASS WITH LIMITATIONS** (staging self-signed TLS verified; production CA-signed certificates must be mounted externally at deployment time)

## 1. Architecture Before & After
- **Before:** `docker-compose.yml` published both `frontend` (`80:8080`, HTTP-only) and `backend` (`8080:8080` direct host exposure). `frontend/nginx.conf` had no TLS, no security headers, and no rate limiting.
- **After:** Only `frontend` (`nginx-unprivileged:1.27-alpine`) publishes host ports (`80:8080` -> `301` HTTPS redirect; `443:8443` -> TLS 1.2/1.3 termination). `backend` is reachable only on the Docker `edge`/`internal` networks; `mysql` and `extractor` remain on the `internal` bridge network only. `application-prod.yml` sets `server.forward-headers-strategy: native` so Spring Boot honors `X-Forwarded-Proto: https`.

## 2. Files Modified
- `frontend/nginx.conf` — HTTP->HTTPS `301` redirect, TLS 1.2/1.3, strict CSP (no `unsafe-inline`/`unsafe-eval`), HSTS (HTTPS-only), `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`, and `limit_req` zones (`auth_limit` 10r/m burst 5 -> `429`, `api_limit` 60r/s burst 40 -> `429`) keyed on `$binary_remote_addr`.
- `frontend/Dockerfile` — Exposed `8080 8443`.
- `docker-compose.yml` — Removed `backend` host port `8080:8080`, added `443:8443` + read-only `${TLS_CERTS_DIR:-./certs}:/etc/nginx/certs:ro` mount + `/healthz` check on `frontend`.
- `backend/src/main/resources/application-prod.yml` — Added `server.forward-headers-strategy: native`.
- `.env.example` — Updated `CORS_ALLOWED_ORIGINS=https://localhost` and added `TLS_CERTS_DIR=./certs`.
- `.gitignore` — Added `certs/`, `*.pem`, `*.key`, `*.crt`.

## 3. Staging Verification Evidence
- **HTTP -> HTTPS Redirect:** `GET http://localhost:18080/` -> `301 Moved Permanently`, `Location: https://localhost/`, `Strict-Transport-Security: None`.
- **HTTPS Security Headers (`GET https://localhost:18443/` -> `200`):**
  - `strict-transport-security: max-age=31536000; includeSubDomains`
  - `content-security-policy: default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none';`
  - `x-content-type-options: nosniff`, `x-frame-options: DENY`, `referrer-policy: strict-origin-when-cross-origin`, `permissions-policy: camera=(), microphone=(), geolocation=(), payment=()`
- **Rate Limiting (`POST https://localhost:18443/api/auth/login` burst of 8):** `[401, 401, 401, 401, 401, 401, 429, 429]`.
- **Chromium CSP Check (`https://localhost:18443/`):** `CONSOLE_ERRORS=[]` (`0` CSP or JS errors).
- **Regressions:** `mvn -B clean test` (`44/44` passed), `npm run typecheck && npm run build` (`0` errors, `41` modules).

## 4. Production Certificate Prerequisite
Mount CA-issued `tls.crt` and `tls.key` into `${TLS_CERTS_DIR}` (`/etc/nginx/certs:ro`) on the target host; never commit private keys or certificates to Git.
