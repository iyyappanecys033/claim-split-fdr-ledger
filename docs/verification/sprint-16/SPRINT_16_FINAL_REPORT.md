# Sprint 16 — Final Report

- **Verdict:** **VERIFIED WITH LIMITATIONS**
- **Resolved:**
  - Bounded PDF FlateDecode decompression (`2 MiB` cap, chunked `zlib.decompressobj()`, truncation/corruption rejection) verified by `13/13` passing extractor tests.
  - Testcontainers `1.20.5` Docker Engine `29.7.2` connection restored (`api.version=1.44`), MySQL 8.0 booted, Flyway V1–V9 applied, and `5/6` `FdrLedgerIntegrationTest` scenarios passed on real MySQL 8.0.
- **Remaining Blockers:**
  - `mysql-it` still fails overall (`13/18` errors): `1` `Lock wait timeout exceeded` in `FdrLedgerIntegrationTest.claimEditAfterAttestationPreservesAttestedStateRaisesMismatchAndBlocksRelease` and `12` errors from `Phase3`/`Phase4`/`Phase5` integration tests hardcoding `jdbc:h2:mem:...` while swept into `mysql-it` by `**/*IntegrationTest.java`.
- **Git Integrity:** Branch `main`, HEAD `f4a96c4`; no commits or pushes occurred.
