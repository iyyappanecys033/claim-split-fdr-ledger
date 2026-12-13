# Final Deployment Validation Report

- **Date:** 2026-12-13
- **Files Validated:** `docker-compose.yml`, `frontend/nginx.conf`, `frontend/Dockerfile`, `backend/Dockerfile`, `extractor/Dockerfile`, `.env.example`, `backend/src/main/resources/application-prod.yml`

## 1. Compose & Network Isolation
- `docker compose config -q` passed (`COMPOSE_CONFIG=PASS`).
- Only `frontend` publishes host ports (`80:80`, `443:443`).
- `mysql`, `extractor`, and `backend` publish zero host ports and reside on internal Docker networks (`fdr_internal` / `fdr_edge`).
- Named volume `fdr_mysql_data` is attached to `mysql:/var/lib/mysql`.

## 2. Reverse Proxy & TLS Configuration (`frontend/nginx.conf`)
- HTTP (`:80`) returns `301` redirect to `https://$host$request_uri`.
- HTTPS (`:443`) configures `ssl_protocols TLSv1.2 TLSv1.3`.
- Security headers configured: `Strict-Transport-Security`, `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`.
- Rate limiting configured: `auth_limit` (`10r/m`) and `api_limit` (`60r/s`).

## 3. Verification Limitations
- `fdr-frontend:ci-test` Docker image built cleanly (`sha256:5b42be93...`).
- Cold-cache `fdr-backend` and `fdr-extractor` Docker builds failed inside the local Docker Desktop VM (`desktop-linux`) because the builder container could not reach PyPI/Maven Central (`No matching distribution found for fastapi>=0.115.12`), so full Compose TLS boot + cold-cache backend/extractor image builds require verification on GitHub-hosted runners or a network-enabled Docker host.
