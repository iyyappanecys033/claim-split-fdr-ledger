# Sprint 16 — Implementation Report

- **Branch:** `main` | **HEAD:** `f4a96c4`
- **Authorized Scope:**
  1. `extractor/app/parser.py` & `extractor/tests/test_extractor.py` — Bounded PDF FlateDecode decompression (`DEFAULT_MAX_DECOMPRESSED_STREAM_BYTES = 2 * 1024 * 1024`).
  2. `backend/pom.xml` & `backend/src/test/resources/application-mysql-it.yml` — Testcontainers Docker API compatibility (`<api.version>1.44</api.version>`) and `mysql-it`-scoped `fdr.auth.demo-enabled: true`.
- **Prohibited Areas Preserved:** Zero changes to production auth, Spring Security, MFA, CSRF, RBAC/ABAC, financial services, Flyway migrations, frontend files, or Git history.
