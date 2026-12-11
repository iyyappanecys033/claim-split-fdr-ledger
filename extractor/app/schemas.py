from typing import Optional, Union
from pydantic import BaseModel, Field


class ExtractedField(BaseModel):
    value: Optional[Union[str, int]] = None
    confidence: float = Field(ge=0.0, le=1.0)


class ExtractionResponse(BaseModel):
    instrument_id: int
    fdr_ref_no: ExtractedField
    bank_code: ExtractedField
    amount_paise: ExtractedField
    issue_date: ExtractedField
    maturity_date: ExtractedField
