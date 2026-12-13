# Sprint 17 — Final Report

- **Verdict:** **VERIFIED**
- **Resolved:**
  1. `mysql-it` Maven profile in `backend/pom.xml` narrowed to `**/FdrLedgerIntegrationTest.java`.
  2. `FdrService.reviewRelease` & `FdrService.decideRelease` refactored with `TransactionTemplate` so `RELEASE_BLOCKED` `REQUIRES_NEW` ledger writes execute synchronously after `TX1` rollback releases the `fdr_instruments(id)` InnoDB `X` lock.
  3. All suites pass: MySQL 8 Testcontainers (`6/6`), H2 backend (`44/44`), Extractor (`13/13`), and Frontend (`tsc --noEmit` + `vite build`).
- **Git Integrity:** Branch `main`, HEAD `f4a96c4`; no commits or pushes occurred.
