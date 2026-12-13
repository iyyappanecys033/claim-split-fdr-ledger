import zlib
from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health():
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json() == {"status": "ok"}


def test_extract_clean_pdf_payload():
    payload = b"%PDF-1.4\nFDR_REF: FDR-9001\nBANK_CODE: HDFC\nAMOUNT_PAISE: 5000000\nISSUE_DATE: 2026-01-10\nMATURITY_DATE: 2027-01-10\n"
    resp = client.post(
        "/extract",
        data={"instrument_id": "42"},
        files={"file": ("clean_fdr.pdf", payload, "application/pdf")},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["instrument_id"] == 42
    assert body["fdr_ref_no"] == {"value": "FDR-9001", "confidence": 0.94}
    assert body["bank_code"] == {"value": "HDFC", "confidence": 0.94}
    assert body["amount_paise"] == {"value": 5000000, "confidence": 0.94}
    assert body["maturity_date"] == {"value": "2027-01-10", "confidence": 0.94}


def test_extract_blurry_filename_lowers_confidence_below_threshold():
    payload = b"%PDF-1.4\nBANK_CODE: ICIC\nAMOUNT_PAISE: 9999999\nMATURITY_DATE: 2028-05-01\n"
    resp = client.post(
        "/extract",
        data={"instrument_id": "7"},
        files={"file": ("blurry_scan.pdf", payload, "application/pdf")},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["bank_code"]["confidence"] < 0.85
    assert body["amount_paise"]["confidence"] < 0.85


def test_pdf_text_parser_mode_decompresses_flate_stream(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    text_ops = (
        b"BT\n"
        b"(FDR_REF: FDR-PDF-77) Tj\n"
        b"(BANK_CODE: AXIS) Tj\n"
        b"(AMOUNT_PAISE: 8800000) Tj\n"
        b"(ISSUE_DATE: 2026-02-01) Tj\n"
        b"(MATURITY_DATE: 2027-02-01) Tj\n"
        b"ET"
    )
    compressed = zlib.compress(text_ops)
    pdf_bytes = (
        b"%PDF-1.4\n1 0 obj << /Filter /FlateDecode >>\nstream\n"
        + compressed
        + b"\nendstream\nendobj\n%%EOF"
    )

    resp = client.post(
        "/extract",
        data={"instrument_id": "99"},
        files={"file": ("compressed_fdr.pdf", pdf_bytes, "application/pdf")},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["fdr_ref_no"]["value"] == "FDR-PDF-77"
    assert body["bank_code"]["value"] == "AXIS"
    assert body["amount_paise"]["value"] == 8800000
    assert body["maturity_date"]["value"] == "2027-02-01"


def _wrap_pdf_stream(stream_bytes: bytes) -> bytes:
    return (
        b"%PDF-1.4\n1 0 obj << /Filter /FlateDecode >>\nstream\n"
        + stream_bytes
        + b"\nendstream\nendobj\n%%EOF"
    )


def test_pdf_sec_01_valid_small_compressed_stream(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    pdf = _wrap_pdf_stream(zlib.compress(b"(FDR_REF: FDR-SEC-01) Tj (BANK_CODE: HDFC) Tj"))
    resp = client.post("/extract", data={"instrument_id": "101"}, files={"file": ("sec01.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] == "FDR-SEC-01"
    assert resp.json()["bank_code"]["value"] == "HDFC"


def test_pdf_sec_02_valid_stream_at_configured_boundary(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    monkeypatch.setenv("MAX_DECOMPRESSED_STREAM_BYTES", "128")
    prefix = b"(FDR_REF: FDR-BOUND-128) Tj "
    payload = prefix + b"A" * (128 - len(prefix))
    assert len(payload) == 128
    pdf = _wrap_pdf_stream(zlib.compress(payload))
    resp = client.post("/extract", data={"instrument_id": "102"}, files={"file": ("sec02.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] == "FDR-BOUND-128"


def test_pdf_sec_03_stream_just_above_configured_boundary_rejected(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    monkeypatch.setenv("MAX_DECOMPRESSED_STREAM_BYTES", "128")
    prefix = b"(FDR_REF: FDR-OVER-129) Tj "
    payload = prefix + b"A" * (129 - len(prefix))
    assert len(payload) == 129
    pdf = _wrap_pdf_stream(zlib.compress(payload))
    resp = client.post("/extract", data={"instrument_id": "103"}, files={"file": ("sec03.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] is None
    assert resp.json()["bank_code"]["value"] == "UNKNOWN"


def test_pdf_sec_04_high_expansion_compressed_stream_rejected(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    monkeypatch.setenv("MAX_DECOMPRESSED_STREAM_BYTES", "4096")
    bomb_payload = b"(FDR_REF: FDR-BOMB-999) Tj " + (b"0" * (2 * 1024 * 1024))
    pdf = _wrap_pdf_stream(zlib.compress(bomb_payload, level=9))
    resp = client.post("/extract", data={"instrument_id": "104"}, files={"file": ("sec04.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] is None
    assert resp.json()["bank_code"]["value"] == "UNKNOWN"


def test_pdf_sec_05_truncated_compressed_stream_rejected(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    compressed = zlib.compress(b"(FDR_REF: FDR-TRUNC-5) Tj (BANK_CODE: SBI) Tj")
    truncated = compressed[:-6]
    pdf = _wrap_pdf_stream(truncated)
    resp = client.post("/extract", data={"instrument_id": "105"}, files={"file": ("sec05.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] is None
    assert resp.json()["bank_code"]["value"] == "UNKNOWN"


def test_pdf_sec_06_corrupted_compressed_stream_rejected(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    compressed = bytearray(zlib.compress(b"(FDR_REF: FDR-CORRUPT-6) Tj (BANK_CODE: ICICI) Tj"))
    compressed[len(compressed) // 2] ^= 0xFF
    pdf = _wrap_pdf_stream(bytes(compressed))
    resp = client.post("/extract", data={"instrument_id": "106"}, files={"file": ("sec06.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] is None
    assert resp.json()["bank_code"]["value"] == "UNKNOWN"


def test_pdf_sec_07_invalid_zlib_data_rejected(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    invalid_zlib = b"\x78\x9c\xff\xff\x00\x00\xde\xad\xbe\xef"
    pdf = _wrap_pdf_stream(invalid_zlib)
    resp = client.post("/extract", data={"instrument_id": "107"}, files={"file": ("sec07.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] is None
    assert resp.json()["bank_code"]["value"] == "UNKNOWN"


def test_pdf_sec_09_empty_stream_safe(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    pdf = _wrap_pdf_stream(b"")
    resp = client.post("/extract", data={"instrument_id": "109"}, files={"file": ("sec09.pdf", pdf, "application/pdf")})
    assert resp.status_code == 200
    assert resp.json()["fdr_ref_no"]["value"] is None
    assert resp.json()["bank_code"]["value"] == "UNKNOWN"


def test_pdf_sec_10_repeated_malicious_input_bounded(monkeypatch):
    monkeypatch.setenv("PARSER_MODE", "pdf_text")
    monkeypatch.setenv("MAX_DECOMPRESSED_STREAM_BYTES", "4096")
    bomb_pdf = _wrap_pdf_stream(zlib.compress(b"Z" * (1024 * 1024), level=9))
    for _ in range(10):
        resp = client.post("/extract", data={"instrument_id": "110"}, files={"file": ("sec10.pdf", bomb_pdf, "application/pdf")})
        assert resp.status_code == 200
        assert resp.json()["bank_code"]["value"] == "UNKNOWN"
