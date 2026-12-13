# Claim-Split FDR Ledger 

An institutional Fixed Deposit Receipt (FDR) governance platform that strictly separates **untrusted institution-submitted claims and OCR drafts** from **independently authenticated bank attestations, release evidence, and tamper-evident regulatory decisions**.

> **Status:** Research / Hackathon Prototype (`DEMO READY WITH LIMITATIONS` — see [Known Limitations](#known-limitations)). Not a production-ready banking system.

---

## 1. Problem Statement & Core Innovation

Traditional security-deposit tracking workflows trust institution-submitted PDFs, manual data entry, or OCR outputs to drive regulatory compliance status. If an institution submits an altered receipt or an OCR extractor hallucinates a maturity date or amount, lifecycle status can be corrupted.

**Core Architectural Principle:**  
*A claim is not proof. An institution-submitted document is not independent bank confirmation. An OCR extraction is not an authoritative financial record.*

The platform enforces a **Claim-Split** trust model:
- `fdr_claims`: Versioned institution claims and untrusted OCR drafts (`confidence < 0.85` flagged `NEEDS_REVIEW`).
- `fdr_attestations`: Independently authenticated bank confirmations verified via per-bank `X-Bank-Key-Id` + constant-time HMAC-SHA256, `Idempotency-Key`, and monotonic `as_of_ts`.
- `fdr_discrepancies`: Deterministic field-level diffs (`MISSING_ATTESTATION`, `AMOUNT_MISMATCH`, `MATURITY_MISMATCH`, `BANK_MISMATCH`, `STATUS_NOT_ACTIVE`) recomputed transactionally.
- `release_evidence` & `release_governance_cases`: Independent bank release confirmation and three-person separation of duties (`Requester != Reviewer != Approver`).
- `decision_ledger`: Append-only SHA-256 hash-chained ledger serialized via `ledger_head` (`PESSIMISTIC_WRITE`), verifiable via `GET /api/ledger/verify`.

---

## 2. System Architecture & Technology Stack

```text
React 19 SPA ──(JSON/HTTP)──▶ Spring Boot 3.4.3 (Java 21) ──▶ MySQL 8 (Flyway V1–V9)
                                      │
                                      └──(HTTP, 4s timeout, internal network)──▶ Python 3.11+ FastAPI Extractor
                                                                                 (untrusted draft only; no DB access)
```

| Layer | Technology |
|---|---|
| **Backend** | Java 21, Spring Boot 3.4.3, Spring Security, Spring Session JDBC, Spring Data JPA, Flyway (`V1`–`V9`), MySQL 8 / H2 (`MODE=MySQL` for tests) |
| **Extractor** | Python 3.11+, FastAPI, Pydantic (`PARSER_MODE=fallback` or `pdf_text`; isolated from MySQL) |
| **Frontend** | React 19, TypeScript 5.7, Vite 6, Tailwind CSS 4, Nginx (unprivileged reverse proxy in Docker) |

---

## 3. Main Features & Governance Workflow

1. **Instrument & Claim Management**: Register instruments keyed by `(institution_id, fdr_ref_no)` and submit versioned claims or PDF uploads (`DRAFT_PENDING` -> async extraction).
2. **Authentication, RBAC & Multi-Tenant ABAC**: Spring Session JDBC (`FDR_SESSION`, `HttpOnly`, `SameSite=Lax`), Argon2id password hashing, TOTP MFA for privileged roles (`SUPER_ADMIN`, `SECURITY_ADMIN`, `INSTITUTION_ADMIN`, `REGULATOR_APPROVER`), database-backed `@PreAuthorize` permissions (`V4`), and `user_institutions` tenant scoping (`V5`).
3. **Bank Verifier Identity & Attestations**: AES-256-GCM encrypted bank HMAC keys (`V7`) with key rotation (`ROTATING`), instant revocation (`REVOKED`), `Idempotency-Key` replay, and monotonic `as_of_ts` (`409 Conflict` on stale events).
4. **Independent Release Evidence & 3-Person SoD**:
   - `POST /api/bank/release-evidence` requires a signed canonical envelope (`method`, `path`, `keyId`, `signedTimestamp`, `idempotencyKey`, `body`), `±300s` freshness window, atomic `V9` idempotency, and bank-code match against the instrument's latest active attestation.
   - `RELEASE_REQUESTED -> RELEASED` requires an active `Requester`, an independent `REGULATOR_REVIEWER`, an independent `REGULATOR_APPROVER` (`Requester != Reviewer != Approver` verified against persisted `users.id`), zero open discrepancies, valid attestation, and verified non-revoked/non-expired `release_evidence`.

---

## 4. Installation & Configuration

### Prerequisites
- Java 21 & Maven 3.9+
- Node.js 20+ & npm
- Python 3.11+ (optional, for extractor sidecar)
- Docker & Docker Compose (required for MySQL 8 and full container stack)

### Environment Variables
Copy `.env.example` to `.env` (never commit `.env`):

| Variable | Purpose |
|---|---|
| `MYSQL_DATABASE`, `DB_USER`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD` | MySQL 8 credentials (used by `docker-compose.yml`) |
| `DB_URL` | JDBC URL in `prod` profile (required when running backend outside Compose) |
| `ATTESTATION_HMAC_SECRET` | >= 32-byte secret (`openssl rand -hex 32`); `ProdSecurityValidator` fails startup on weak/dev values |
| `MFA_ENCRYPTION_KEY_B64` | Base64 32-byte AES-256-GCM key (`openssl rand -base64 32`) for TOTP & bank verifier secrets |
| `BOOTSTRAP_ENABLED` | Set `true` only for initial one-time `SUPER_ADMIN` activation |
| `EXTRACTOR_BASE_URL` | Internal extractor URL (e.g. `http://extractor:8001`) |
| `CORS_ALLOWED_ORIGINS` | Allowed frontend origin(s) in `prod` |
| `DEMO_AUTH_ENABLED`, `VITE_DEMO_MODE` | Keep `false` in `prod`; `true` enables legacy demo-header mode for staged UI demos |

See [DEPLOY.md](DEPLOY.md) for container startup and rollback instructions.

---

## 5. Testing

### Backend (H2 `MODE=MySQL`)
```bash
cd backend
mvn -B clean test
```
### Frontend
```bash
cd frontend
npm run typecheck
npm run build
```
### MySQL 8 Integration (`mysql-it`, requires Docker)
```bash
cd backend
mvn -B test -Pmysql-it
```

### Extractor (`pytest`)
```bash
cd extractor
pytest -v
```

---

## 6. Demo & Verification Evidence

- **Full 10-Step Authenticated Governance Workflow (API / Integration Suite)**:
  Exercised end-to-end in [Phase5ReleaseGovernanceIntegrationTest.java](backend/src/test/java/com/fdrledger/security/Phase5ReleaseGovernanceIntegrationTest.java):
  1. Bootstrap / login and provision institution & role-scoped users
  2. Register FDR instrument and submit claim (`INSTITUTION_USER`)
  3. Provision bank verifier key (`SUPER_ADMIN`) & ingest signed bank attestation (`POST /api/attestations`)
  4. Verify deterministic discrepancy detection
  5. Submit signed machine bank release evidence (`POST /api/bank/release-evidence`)
  6. Submit release request (`POST /api/fdrs/{id}/release-request`)
  7. Independent review (`POST /api/fdrs/{id}/release-review` as `REGULATOR_REVIEWER`)
  8. Independent final approval (`POST /api/fdrs/{id}/release-decision` as `REGULATOR_APPROVER`)
  9. Verify `RELEASED` state and SoD/evidence failure gates (`403` / `409`)
  10. Verify unbroken SHA-256 hash chain (`GET /api/ledger/verify`)

- **Authenticated Enterprise React UI**:
  Supports Spring Session JDBC + CSRF authentication, TOTP MFA enrollment (`PRE_MFA_SETUP`), role-specific dashboards, FDR registry & side-by-side Claim vs. Attestation comparison, document upload & untrusted OCR confidence inspection, bank attestation & release evidence consoles, regulatory review/approval queues, SHA-256 audit ledger verification, and administration views.

---

## 7. Security Architecture & Known Limitations

Architecture, threat-modeling, and release verification references are available in [docs/ENTERPRISE_SECURITY_ARCHITECTURE.md](docs/ENTERPRISE_SECURITY_ARCHITECTURE.md), [docs/THREAT_MODEL.md](docs/THREAT_MODEL.md), and [docs/release/FINAL_RELEASE_READINESS_REPORT.md](docs/release/FINAL_RELEASE_READINESS_REPORT.md).

### Verified Test & Build Status
- **Backend (H2 `MODE=MySQL`)**: `44/44` passed (`mvn -B clean test`).
- **Backend (MySQL `8.0.46` Testcontainers)**: `6/6` passed (`mvn -B test -Pmysql-it`).
- **Extractor (`pytest`)**: `13/13` passed (including bounded `2 MiB` FlateDecode decompression-bomb protection).
- **Frontend**: TypeScript typecheck (`tsc --noEmit`) and production Vite build (`npm run build`) passed.

### Known Limitations
- **Raster OCR**: `UploadValidator` accepts PDF, PNG, and JPEG magic bytes, while the isolated FastAPI extractor parses text-stream/FlateDecode PDFs and deterministic text payloads without a raster OCR engine (Tesseract/Vision) for scanned images.
- **Seeded Local Accounts (`V10__seed_rbac_users.sql`)**: Seeds 6 of 8 roles (`REGULATOR_APPROVER` and `SUPER_ADMIN` require TOTP enrollment on first login; `INSTITUTION_ADMIN` and `SECURITY_ADMIN` are provisioned via invitation/admin APIs).
