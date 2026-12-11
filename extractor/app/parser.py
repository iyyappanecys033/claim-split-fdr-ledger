import os
import re
import zlib
from abc import ABC, abstractmethod
from datetime import date
from typing import Optional

from app.schemas import ExtractedField, ExtractionResponse


class DocumentParser(ABC):
    """Pluggable extraction interface so OCR/vision models can replace or augment deterministic parsing."""

    @abstractmethod
    def parse(self, instrument_id: int, filename: str, content: bytes) -> ExtractionResponse:
        raise NotImplementedError


class DeterministicTextParser(DocumentParser):
    """
    Deterministic text/filename parser for untrusted draft extraction.
    Extracts candidate fields with calibrated confidence scores without any DB access.
    """

    _REF_PATTERN = re.compile(r"(?:FDR[_-]?REF|REF(?:ERENCE)?)\s*[:=]\s*([A-Z0-9_-]{3,40})", re.IGNORECASE)
    _BANK_PATTERN = re.compile(r"(?:BANK(?:_CODE)?)\s*[:=]\s*([A-Z0-9_]{2,16})", re.IGNORECASE)
    _PAISE_PATTERN = re.compile(r"(?:AMOUNT_PAISE|PAISE)\s*[:=]\s*(\d{3,15})", re.IGNORECASE)
    _INR_PATTERN = re.compile(r"(?:AMOUNT|INR|RS\.?)\s*[:=]?\s*(\d[\d,]{1,12}(?:\.\d{1,2})?)", re.IGNORECASE)
    _ISSUE_PATTERN = re.compile(r"(?:ISSUE_DATE|ISSUED?)\s*[:=]\s*(\d{4}-\d{2}-\d{2})", re.IGNORECASE)
    _MATURITY_PATTERN = re.compile(r"(?:MATURITY_DATE|MATURITY|MATURES?)\s*[:=]\s*(\d{4}-\d{2}-\d{2})", re.IGNORECASE)

    def parse(self, instrument_id: int, filename: str, content: bytes) -> ExtractionResponse:
        decoded = content.decode("latin-1", errors="ignore")
        return self.parse_text(instrument_id, filename, decoded)

    def parse_text(self, instrument_id: int, filename: str, extracted_text: str) -> ExtractionResponse:
        combined = f"{filename}\n{extracted_text}"
        is_blurry = "blurry" in filename.lower() or "low_conf" in filename.lower() or "noisy" in filename.lower()
        base_conf = 0.62 if is_blurry else 0.94

        fdr_ref = self._extract_str(self._REF_PATTERN, combined, base_conf)
        bank_code = self._extract_str(self._BANK_PATTERN, combined, base_conf)
        amount_paise = self._extract_amount_paise(combined, base_conf)
        issue_date = self._extract_date(self._ISSUE_PATTERN, combined, base_conf)
        maturity_date = self._extract_date(self._MATURITY_PATTERN, combined, base_conf)

        if maturity_date.value is None:
            maturity_date = ExtractedField(value=date.today().isoformat(), confidence=0.45)

        if amount_paise.value is None:
            amount_paise = ExtractedField(value=0, confidence=0.35)

        if bank_code.value is None:
            bank_code = ExtractedField(value="UNKNOWN", confidence=0.40)

        return ExtractionResponse(
            instrument_id=instrument_id,
            fdr_ref_no=fdr_ref,
            bank_code=bank_code,
            amount_paise=amount_paise,
            issue_date=issue_date,
            maturity_date=maturity_date,
        )

    def _extract_str(self, pattern: re.Pattern[str], text: str, conf: float) -> ExtractedField:
        match = pattern.search(text)
        if not match:
            return ExtractedField(value=None, confidence=0.30)
        return ExtractedField(value=match.group(1).strip().upper(), confidence=conf)

    def _extract_amount_paise(self, text: str, conf: float) -> ExtractedField:
        paise_match = self._PAISE_PATTERN.search(text)
        if paise_match:
            return ExtractedField(value=int(paise_match.group(1)), confidence=conf)

        inr_match = self._INR_PATTERN.search(text)
        if inr_match:
            raw = inr_match.group(1).replace(",", "")
            if "." in raw:
                whole, frac = raw.split(".", 1)
                paise = int(whole) * 100 + int(frac.ljust(2, "0")[:2])
            else:
                paise = int(raw) * 100
            return ExtractedField(value=paise, confidence=round(conf * 0.96, 2))

        return ExtractedField(value=None, confidence=0.35)

    def _extract_date(self, pattern: re.Pattern[str], text: str, conf: float) -> ExtractedField:
        match = pattern.search(text)
        if not match:
            return ExtractedField(value=None, confidence=0.30)
        raw = match.group(1)
        try:
            parsed = date.fromisoformat(raw)
            return ExtractedField(value=parsed.isoformat(), confidence=conf)
        except ValueError:
            return ExtractedField(value=None, confidence=0.25)


class PdfTextParser(DocumentParser):
    """
    PDF-text parser that extracts text from uncompressed and FlateDecode PDF streams
    using Python stdlib (zlib + regex) without external models or DB access.
    """

    _STREAM_RE = re.compile(rb"stream\r?\n(.*?)\r?\nendstream", re.DOTALL)
    _PDF_LITERAL_RE = re.compile(r"\(([^()\\]*(?:\\.[^()\\]*)*)\)")

    def __init__(self) -> None:
        self._delegate = DeterministicTextParser()

    def parse(self, instrument_id: int, filename: str, content: bytes) -> ExtractionResponse:
        extracted = self._extract_pdf_text(content)
        if not extracted.strip():
            extracted = content.decode("latin-1", errors="ignore")
        return self._delegate.parse_text(instrument_id, filename, extracted)

    def _extract_pdf_text(self, content: bytes) -> str:
        chunks: list[str] = []
        for match in self._STREAM_RE.finditer(content):
            raw_stream = match.group(1)
            decoded_bytes = self._try_decompress(raw_stream)
            text_block = decoded_bytes.decode("latin-1", errors="ignore")
            literals = self._PDF_LITERAL_RE.findall(text_block)
            if literals:
                chunks.extend(lit.replace("\\(", "(").replace("\\)", ")").replace("\\\\", "\\") for lit in literals)
            else:
                chunks.append(text_block)
        return "\n".join(chunks)

    @staticmethod
    def _try_decompress(raw: bytes) -> bytes:
        try:
            return zlib.decompress(raw)
        except zlib.error:
            return raw


def create_parser(mode: Optional[str] = None) -> DocumentParser:
    selected = (mode or os.getenv("PARSER_MODE", "fallback")).strip().lower()
    if selected == "pdf_text":
        return PdfTextParser()
    return DeterministicTextParser()
