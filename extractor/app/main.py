from fastapi import FastAPI, File, Form, UploadFile

from app.parser import create_parser
from app.schemas import ExtractionResponse

app = FastAPI(title="FDR Untrusted Extraction Sidecar", version="1.0.0")


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}


@app.post("/extract", response_model=ExtractionResponse)
async def extract_document(
    instrument_id: int = Form(...),
    file: UploadFile = File(...),
) -> ExtractionResponse:
    content = await file.read()
    filename = file.filename or "upload.bin"
    parser = create_parser()
    return parser.parse(instrument_id=instrument_id, filename=filename, content=content)
