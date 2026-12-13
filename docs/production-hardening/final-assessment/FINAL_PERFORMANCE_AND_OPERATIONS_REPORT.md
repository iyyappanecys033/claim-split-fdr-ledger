# Final Performance and Operations Report

- **Date:** 2026-12-13
- **Target Stack:** `http://localhost:8080` (`fdr-preview-backend` + `fdr-preview-mysql` `8.0.46`)
- **Tool:** Python `httpx.AsyncClient` (`s22_perf_benchmark.py`)

## 1. Controlled Benchmark Results

| Scenario | Requests | Concurrency | Duration (s) | Throughput (RPS) | p50 (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Errors | Statuses |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| 1. Baseline `AUDITOR` `GET /api/fdrs` | 100 | 10 | 0.840 | 119.08 | 56.94 | 61.51 | 351.16 | 369.71 | 0 | `200`: 100 |
| 2. Mixed Read (`fdrs`, `detail`, `ledger/verify`) | 120 | 10 | 0.771 | 155.74 | 60.49 | 70.42 | 76.28 | 102.95 | 0 | `200`: 120 |
| 3. Concurrent Multi-Tenant Writes (`TENANT-A` & `TENANT-B`) | 20 | 4 | 0.556 | 35.97 | 34.33 | 296.72 | 298.29 | 303.19 | 0 | `201`: 20 |
| 4. Burst `GET /api/ledger/verify` | 200 | 20 | 1.687 | 118.58 | 140.22 | 266.18 | 322.09 | 587.03 | 0 | `200`: 200 |

## 2. Resource & Observability Observations
- **Container Footprint (`docker stats --no-stream`):**
  - `fdr-preview-backend`: `0.21%` CPU, `502.1 MiB / 7.606 GiB`
  - `fdr-preview-mysql`: `1.32%` CPU, `421.9 MiB / 7.606 GiB`
  - `fdr-preview-frontend`: `0.00%` CPU, `13.66 MiB / 7.606 GiB`
- **Health Endpoints:** `/actuator/health` (`liveness`, `readiness` groups) returning `{"status":"UP","groups":["liveness","readiness"]}`; Extractor `/health` returning `{"status":"ok"}`.
- **Observability Gaps:** Centralized log aggregation (ELK/Loki) and Prometheus/Alertmanager scraping are not yet configured for production.
