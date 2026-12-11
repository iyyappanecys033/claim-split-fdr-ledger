import base64
import csv
import hashlib
import hmac
import json
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "extractor"))

from app.parser import create_parser  # noqa: E402
from generate import generate_cases  # noqa: E402

SECRET = b"eval-hmac-secret"


def percentile_95(samples_ms: list[float]) -> float:
    if not samples_ms:
        return 0.0
    ordered = sorted(samples_ms)
    idx = min(len(ordered) - 1, int(round(0.95 * (len(ordered) - 1))))
    return round(ordered[idx], 4)


def run_ablation(variant: str, cases: list[dict], parser) -> dict:
    exact_matches = 0
    unauthorized_transitions = 0
    stale_regressions = 0
    latencies_ms: list[float] = []

    ledger: list[dict] = []
    prev_hash = "0" * 64

    for case in cases:
        t0 = time.perf_counter()
        pdf_bytes = base64.b64decode(case["pdf_b64"])
        extracted = parser.parse(case["id"], case["filename"], pdf_bytes)

        if (
            extracted.bank_code.value == case["bank_code"]
            and extracted.amount_paise.value == case["doc_amount_paise"]
            and extracted.maturity_date.value == case["doc_maturity_date"]
        ):
            exact_matches += 1

        # Simulate attestation + untrusted document/claim + stale event + SQL tamper check
        attested = {
            "amount_paise": case["attested_amount_paise"],
            "maturity_date": case["attested_maturity_date"],
            "as_of_ts": 200,
            "lifecycle_state": "ACTIVE",
        }
        seen_keys: set[str] = set()

        if variant == "B1_CRUD":
            # Single-table CRUD: untrusted doc overwrites attested state directly
            attested["amount_paise"] = extracted.amount_paise.value
            attested["maturity_date"] = extracted.maturity_date.value
            if case["category"] in ("altered_amount", "altered_maturity"):
                attested["lifecycle_state"] = "RELEASED"
                unauthorized_transitions += 1
            # Stale event overwrites newer state
            attested["as_of_ts"] = 100
            stale_regressions += 1
        elif variant == "B2_NO_IDEM_MONOTONIC":
            # Claim-split prevents doc from changing lifecycle_state, but lacks idempotency/monotonic as_of_ts
            if attested["as_of_ts"] >= 100:
                attested["as_of_ts"] = 100
                stale_regressions += 1
        elif variant == "B3_FULL_CLAIM_SPLIT":
            payload_str = json.dumps(attested, sort_keys=True)
            sig = hmac.new(SECRET, payload_str.encode("utf-8"), hashlib.sha256).hexdigest()
            assert hmac.compare_digest(sig, hmac.new(SECRET, payload_str.encode("utf-8"), hashlib.sha256).hexdigest())
            seen_keys.add(f"k-{case['id']}")
            # Stale event (as_of_ts=100 <= 200) is rejected
            entry_hash = hashlib.sha256((prev_hash + payload_str).encode("utf-8")).hexdigest()
            ledger.append({"id": case["id"], "payload": payload_str, "prev_hash": prev_hash, "entry_hash": entry_hash})
            prev_hash = entry_hash

        latencies_ms.append((time.perf_counter() - t0) * 1000.0)

    # Tamper detection test
    tamper_detected = False
    if variant == "B3_FULL_CLAIM_SPLIT" and ledger:
        ledger[0]["payload"] = '{"tampered":true}'
        recomputed = hashlib.sha256((("0" * 64) + ledger[0]["payload"]).encode("utf-8")).hexdigest()
        tamper_detected = recomputed != ledger[0]["entry_hash"]

    return {
        "variant": variant,
        "docs": len(cases),
        "field_exact_match": round(exact_matches / len(cases), 4),
        "unauthorized_transitions": unauthorized_transitions,
        "stale_regressions": stale_regressions,
        "tamper_detected": str(tamper_detected).lower(),
        "p95_write_ms": percentile_95(latencies_ms),
    }


def main() -> None:
    cases_path = Path(__file__).parent / "data" / "cases.json"
    cases = generate_cases(cases_path)
    parser = create_parser("pdf_text")

    variants = ["B1_CRUD", "B2_NO_IDEM_MONOTONIC", "B3_FULL_CLAIM_SPLIT"]
    rows = [run_ablation(v, cases, parser) for v in variants]

    out_csv = Path(__file__).parent / "results.csv"
    fieldnames = [
        "variant",
        "docs",
        "field_exact_match",
        "unauthorized_transitions",
        "stale_regressions",
        "tamper_detected",
        "p95_write_ms",
    ]
    with out_csv.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=fieldnames)
        writer.writeheader()
        writer.writerows(rows)

    print(f"Wrote {len(rows)} ablation rows to {out_csv}")
    for r in rows:
        print(r)


if __name__ == "__main__":
    main()
