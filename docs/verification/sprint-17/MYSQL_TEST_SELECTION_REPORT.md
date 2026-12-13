# MySQL Test Selection Report

- **Before (`backend/pom.xml`):** `<include>**/*IntegrationTest.java</include>` swept H2-hardcoded `Phase3AuthIntegrationTest` (`3`), `Phase4AuthorizationIntegrationTest` (`4`), and `Phase5ReleaseGovernanceIntegrationTest` (`5`) into `mysql-it`, causing `12` `ContainerDatabaseDriver` errors.
- **After (`backend/pom.xml`):** `<include>**/FdrLedgerIntegrationTest.java</include>` in `mysql-it`.
- **Verification:**
  - `mvn -B test -Pmysql-it`: Executed **only** `FdrLedgerIntegrationTest` (`6` tests; `0` `ContainerDatabaseDriver` errors; `5` passed, `1` MySQL InnoDB lock-wait error).
  - `mvn -B clean test`: Executed all **`44/44`** tests including `Phase3AuthIntegrationTest`, `Phase4AuthorizationIntegrationTest`, `Phase5ReleaseGovernanceIntegrationTest`, `FdrLedgerIntegrationTest`, unit tests, and Flyway migration tests.
