# FDR Verification 00 — Environment & Repository Discovery Report

**Date:** 2026-12-13  
**Mode:** Read-only discovery

## 1. Repository Baseline
- **Project Root:** `C:\Users\Iyyappan E\Folders\Desktop\IBM`
- **Git Branch:** `main`
- **HEAD Commit:** `f4a96c4` (`chore(frontend): remove SIH26265 label from UI`)
- **Baseline Tag:** `v1.0-phase0-baseline` (`dab9afe`)
- **Uncommitted Changes:** `M frontend/src/components/LoginPanel.tsx` (removal of quick-fill seeded account buttons)

## 2. Component & Runtime Inventory
| Component | Technology / Version | Location | Status |
|---|---|---|---|
| **Frontend** | React 19, TypeScript 5.7.3, Vite 6.4.6, Tailwind CSS 4 | `frontend/` | Running on `http://localhost:5173/` (`200`) |
| **Backend** | Java 25.0.2 (Maven target 21), Spring Boot 3.4.3, Spring Security, Spring Session JDBC, Flyway | `backend/` | Running on `http://localhost:8080` (`UP`) |
| **Database** | MySQL 8.0.45 (`fdr_ledger`), Flyway `V1`–`V9` + `local` `V10` | `localhost:3306` | Running, 27 tables verified |
| **Extractor** | Python 3.14.7 (`.venv`), FastAPI, Uvicorn | `extractor/` | Running on `http://127.0.0.1:8001` (`ok`) |

## 3. Environmental Limitations
1. **Docker Desktop:** Daemon is not running on the host (`mysql-it` Testcontainers and `docker compose` runtime are `BLOCKED`). Live MySQL 8.0.45 is running directly on `localhost:3306` instead.
2. **Chrome Remote Debugging:** Not enabled on host Chrome (`chrome://inspect/#remote-debugging`), blocking automated browser click-through (`browser` subagent); UI API integration is verified via Vite proxy (`http://localhost:5173/api/...`).
