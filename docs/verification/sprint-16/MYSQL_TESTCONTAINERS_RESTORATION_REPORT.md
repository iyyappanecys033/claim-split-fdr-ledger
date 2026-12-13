# MySQL Testcontainers Restoration Report

## 1. Environment & Changes
- **Docker:** Docker Desktop `4.89.0`, Engine `29.7.2`, Server API `1.55` (minimum `1.40`), `mysql:8.0` image present.
- **`backend/pom.xml` (`mysql-it` profile):** Added `<api.version>1.44</api.version>` in `<systemPropertyVariables>`.
- **`backend/src/test/resources/application-mysql-it.yml`:** Added `fdr.auth.demo-enabled: true` strictly inside the `mysql-it` test profile.

## 2. Execution Results (`mvn -B test -Pmysql-it`)
- **Docker & MySQL 8 Startup:** **SUCCEEDED** — Testcontainers `1.20.5` connected via `npipe:////./pipe/docker_engine`, started `testcontainers/ryuk:0.11.0` and `mysql:8.0`, and applied Flyway V1–V9 migrations.
- **`FdrLedgerIntegrationTest`:** `5/6` tests **PASSED** on real MySQL 8.0 (`poisonedHttpExtractorResponseUpdatesDraftOnlyAndSurfacesNeedsReview`, `institutionUserAndAuditorCannotCallReleaseDecisionOrMutateClaimsAsAuditor`, `duplicateIdempotencyKeyIsNoOpAndStaleAsOfTsReturns409AndBadHmacReturns401`, `concurrentAttestationsProduceZeroLostUpdatesAndSingleUnbrokenHashChain`, `ledgerVerifyDetectsDirectSqlTamperingWithExactFirstBrokenId`).
  - `1/6` errored: `claimEditAfterAttestationPreservesAttestedStateRaisesMismatchAndBlocksRelease` hit `PessimisticLockingFailureException: Lock wait timeout exceeded` on `insert into decision_ledger`.
- **H2-Only Integration Tests Swept by `**/*IntegrationTest.java` (`12/12` errors):** `Phase3AuthIntegrationTest` (`3`), `Phase4AuthorizationIntegrationTest` (`4`), and `Phase5ReleaseGovernanceIntegrationTest` (`5`) hardcode `spring.datasource.url=jdbc:h2:mem:...`, which `ContainerDatabaseDriver` rejects (`pom.xml` `<include>` wildcard sweeps all `*IntegrationTest.java` instead of `FdrLedgerIntegrationTest.java` alone).
