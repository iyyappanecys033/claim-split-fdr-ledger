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
