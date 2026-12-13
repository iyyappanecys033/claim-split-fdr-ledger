# API & Database QA Report

## 1. Live API Security & Authorization Checks (`http://localhost:8080`)
- **Unauthenticated `GET /api/fdrs`, `/api/ledger`, `/api/ledger/verify`, `/api/bank-verifiers`:** `401`
- **Unauthenticated `POST /api/fdrs`:** `403` (CSRF)
- **Missing `X-XSRF-TOKEN` with valid session (`POST /api/fdrs`):** `403`
- **Dev header spoofing (`X-Demo-Role: REGULATOR_APPROVER`, `X-Actor-Id: spoof`):** `401`
- **Post-logout `GET /api/auth/me`:** `401` across all 6 tested accounts

## 2. Database & Migration Status
- **H2 `MODE=MySQL` Automated Suite (`mvn -B clean test`):** `44/44` passed (`ProdSecurityValidatorTest`, `CanonicalJsonServiceTest`, `DiscrepancyEngineTest`, `LifecycleStateMachineTest`, `UploadValidatorTest`, `FdrLedgerIntegrationTest`, `Phase3AuthIntegrationTest`, `Phase3SecurityUnitTest`, `Phase4AuthorizationIntegrationTest`, `Phase5ReleaseGovernanceIntegrationTest`, `Phase2AFlywayMigrationTest`, `Phase2BFlywayMigrationTest`).
- **MySQL 8 Testcontainers (`mvn -B test -Pmysql-it`):** **FAILED / BLOCKED** — Default run failed (`18/18` errors) with `BadRequestException (Status 400)` because Docker Engine `29.7.2` requires API `>= 1.40` while Testcontainers `1.20.5` defaults below `1.40`. Diagnostic run with `-DargLine=-Dapi.version=1.44` booted `mysql:8.0` and applied Flyway V1–V9, then `FdrLedgerIntegrationTest` failed `6/6` (`403`) because `application-mysql-it.yml` omits `fdr.auth.demo-enabled: true`.
