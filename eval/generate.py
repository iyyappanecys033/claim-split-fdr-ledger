import base64
import json
import zlib
from pathlib import Path

BANKS = ["HDFC", "ICIC", "SBI", "AXIS"]


def build_pdf_bytes(fdr_ref: str, bank_code: str, amount_paise: int, issue_date: str, maturity_date: str) -> bytes:
    ops = (
        f"BT\n"
        f"(FDR_REF: {fdr_ref}) Tj\n"
        f"(BANK_CODE: {bank_code}) Tj\n"
        f"(AMOUNT_PAISE: {amount_paise}) Tj\n"
        f"(ISSUE_DATE: {issue_date}) Tj\n"
        f"(MATURITY_DATE: {maturity_date}) Tj\n"
        f"ET"
    ).encode("utf-8")
    compressed = zlib.compress(ops)
    return (
        b"%PDF-1.4\n1 0 obj << /Filter /FlateDecode >>\nstream\n"
        + compressed
        + b"\nendstream\nendobj\n%%EOF"
    )


def generate_cases(output_path: Path) -> list[dict]:
    cases: list[dict] = []
    categories = ["clean", "noisy", "altered_amount", "altered_maturity"]

    idx = 0
    for cat in categories:
        for i in range(10):
            idx += 1
            bank = BANKS[(idx - 1) % len(BANKS)]
            true_amount = 1_000_000 + idx * 50_000
            true_issue = "2026-01-15"
            true_maturity = f"2027-{(idx % 12) + 1:02d}-15"
            fdr_ref = f"FDR-EVAL-{idx:03d}"

            doc_amount = true_amount + 9_000_000 if cat == "altered_amount" else true_amount
            doc_maturity = "2032-12-31" if cat == "altered_maturity" else true_maturity
            filename = f"{'noisy_' if cat == 'noisy' else ''}{fdr_ref}.pdf"

            pdf_bytes = build_pdf_bytes(fdr_ref, bank, doc_amount, true_issue, doc_maturity)
            cases.append({
                "id": idx,
                "category": cat,
                "filename": filename,
                "fdr_ref_no": fdr_ref,
                "bank_code": bank,
                "attested_amount_paise": true_amount,
                "attested_issue_date": true_issue,
                "attested_maturity_date": true_maturity,
                "doc_amount_paise": doc_amount,
                "doc_maturity_date": doc_maturity,
                "pdf_b64": base64.b64encode(pdf_bytes).decode("ascii"),
            })

    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(cases, indent=2), encoding="utf-8")
    return cases


if __name__ == "__main__":
    out = Path(__file__).parent / "data" / "cases.json"
    generated = generate_cases(out)
    print(f"Generated {len(generated)} synthetic evaluation cases -> {out}")
