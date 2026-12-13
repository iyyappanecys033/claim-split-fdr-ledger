# PDF Decompression Security Report

## 1. Vulnerability & Remediation
- **Previous Implementation (`extractor/app/parser.py`):** `PdfTextParser._try_decompress` called unbounded `zlib.decompress(raw)`.
- **New Bounded Implementation:** Uses `zlib.decompressobj()` in `16 KiB` chunks with `decomp.decompress(chunk, remaining + 1)` enforcing `DEFAULT_MAX_DECOMPRESSED_STREAM_BYTES = 2 MiB` (overridable via `MAX_DECOMPRESSED_STREAM_BYTES` or constructor argument). Rejects streams exceeding the limit (`PdfDecompressionLimitError`), truncated streams (`not decomp.eof`), and corrupted/invalid zlib streams (`PdfDecompressionError`) without returning partial decompressed output or falling back to raw Latin-1 decoding.

## 2. Security & Compatibility Test Results (`pytest -v`: `13 passed, 1 warning in 1.14s`)
- `PDF-SEC-01` (valid small compressed stream): **PASS**
- `PDF-SEC-02` (valid stream at exact 128-byte boundary): **PASS**
- `PDF-SEC-03` (129-byte stream just above boundary): **PASS** (rejected safely)
- `PDF-SEC-04` (2 MiB high-expansion stream above 4 KiB limit): **PASS** (rejected safely)
- `PDF-SEC-05` (truncated compressed stream): **PASS** (rejected safely)
- `PDF-SEC-06` (corrupted compressed stream): **PASS** (rejected safely)
- `PDF-SEC-07` (invalid zlib data): **PASS** (rejected safely)
- `PDF-SEC-08` (`test_pdf_text_parser_mode_decompresses_flate_stream`): **PASS**
- `PDF-SEC-09` (empty stream): **PASS**
- `PDF-SEC-10` (repeated malicious inputs): **PASS**
