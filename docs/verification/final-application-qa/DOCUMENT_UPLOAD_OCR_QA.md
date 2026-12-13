# Document Upload & OCR QA Report

## 1. Supported Formats & Validation (`UploadValidator.java`)
- **PDF:** Magic bytes `%PDF-` (`.pdf`, `application/pdf`)
- **PNG:** Magic bytes `89 50 4E 47 0D 0A 1A 0A` (`.png`, `image/png`)
- **JPEG:** Magic bytes `FF D8 FF` (`.jpg`, `image/jpeg`)
- **Size & Empty Checks:** Rejects `null`/0-byte files (`"Uploaded file is empty"`) and files exceeding `maxBytes` (`10 MB` in UI/config). Verified in `UploadValidatorTest` (`2/2` passed).

## 2. Live Extractor Execution (`http://127.0.0.1:8001/extract`)
| Case | HTTP Status | `fdr_ref_no` (conf) | `bank_code` (conf) | `amount_paise` (conf) | Notes |
|---|---:|---|---|---|---|
| `clean_text_pdf` | `200` | `FDR-QA-9001` (`0.94`) | `HDFC` (`0.94`) | `5000000` (`0.94`) | All 5 fields extracted >= `0.85` |
| `blurry_filename_pdf` | `200` | `FDR-QA-9002` (`0.62`) | `SBI` (`0.62`) | `1000000` (`0.62`) | Below `0.85` -> flagged `NEEDS_REVIEW` |
| `flate_stream_pdf` (default `PARSER_MODE=fallback`) | `200` | `null` (`0.30`) | `UNKNOWN` (`0.40`) | `0` (`0.35`) | Requires `PARSER_MODE=pdf_text` (verified in `pytest` `test_pdf_text_parser_mode_decompresses_flate_stream`) |
| `raster_png_no_ocr` | `200` | `null` (`0.30`) | `UNKNOWN` (`0.40`) | `0` (`0.35`) | No raster OCR engine implemented; safe fallback defaults |
| `empty_file` | `200` | `null` (`0.30`) | `UNKNOWN` (`0.40`) | `0` (`0.35`) | Backend `UploadValidator` rejects 0-byte uploads before extractor call |
| `path_traversal_name` (`../../etc/passwd.pdf`) | `200` | `FDR-QA-9001` (`0.94`) | `HDFC` (`0.94`) | `5000000` (`0.94`) | Filename is not used for filesystem writes in extractor |

## 3. Trust Boundaries
- Extractor has zero database credentials or network access to MySQL.
- `DocumentExtractionService` writes only untrusted draft `fdr_claims` (`source = EXTRACTOR`) and never mutates `fdr_attestations` or `fdr_instruments.lifecycle_state` (verified in `FdrLedgerIntegrationTest`).
