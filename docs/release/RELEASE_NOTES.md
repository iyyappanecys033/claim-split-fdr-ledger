# Release Notes — Claim-Split FDR Ledger v1.0

**Release Date:** December 13, 2026

## Highlights
- **Claim-Split Financial Governance:** Strict separation between untrusted institution claims/OCR drafts, HMAC-authenticated bank attestations, deterministic discrepancies, three-person release governance (`Requester != Reviewer != Approver`), and a SHA-256 hash-chained `decision_ledger`.
- **Enterprise Role-Based UI:** Dedicated workspaces for institutional operators, bank verifiers, regulatory reviewers/approvers, auditors, and platform administrators with Spring Session JDBC, CSRF, and mandatory TOTP MFA enforcement.
- **Hardened PDF Extraction & MySQL 8 Verification:** Bounded `2 MiB` FlateDecode decompression protection and verified MySQL `8.0.46` Testcontainers integration (`6/6`) alongside H2 (`44/44`), Extractor (`13/13`), and Frontend builds.

See [README.md](../../README.md) and [DEPLOY.md](../../DEPLOY.md) for setup and execution instructions.
