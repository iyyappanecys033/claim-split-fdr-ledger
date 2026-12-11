package com.fdrledger.api;

import com.fdrledger.api.dto.ApiDtos.*;
import com.fdrledger.config.ActorContext;
import com.fdrledger.service.DocumentExtractionService;
import com.fdrledger.service.FdrService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/fdrs")
public class FdrController {

    private final FdrService fdrService;
    private final DocumentExtractionService extractionService;

    public FdrController(FdrService fdrService, DocumentExtractionService extractionService) {
        this.fdrService = fdrService;
        this.extractionService = extractionService;
    }

    @GetMapping
    public List<InstrumentSummaryResponse> list() {
        return fdrService.listInstruments();
    }

    @PostMapping
    public ResponseEntity<InstrumentSummaryResponse> register(
            @Valid @RequestBody CreateInstrumentRequest request,
            @RequestAttribute(ActorContext.REQUEST_ATTR) ActorContext actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(fdrService.registerInstrument(request, actor));
    }

    @GetMapping("/{id}")
    public InstrumentDetailResponse getDetail(@PathVariable Long id) {
        return fdrService.getInstrumentDetail(id);
    }

    @PostMapping(value = "/{id}/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentUploadResponse> uploadDocument(
            @PathVariable Long id,
            @RequestPart("file") MultipartFile file,
            @RequestAttribute(ActorContext.REQUEST_ATTR) ActorContext actor
    ) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(extractionService.handleUpload(id, file, actor));
    }

    @PostMapping("/{id}/claims")
    public ResponseEntity<ClaimResponse> submitClaim(
            @PathVariable Long id,
            @Valid @RequestBody SubmitClaimRequest request,
            @RequestAttribute(ActorContext.REQUEST_ATTR) ActorContext actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(fdrService.submitManualClaim(id, request, actor));
    }

    @PostMapping("/{id}/release-request")
    public InstrumentSummaryResponse requestRelease(
            @PathVariable Long id,
            @RequestBody(required = false) ReleaseRequestBody body,
            @RequestAttribute(ActorContext.REQUEST_ATTR) ActorContext actor
    ) {
        return fdrService.requestRelease(id, body, actor);
    }

    @PostMapping("/{id}/release-decision")
    public InstrumentSummaryResponse decideRelease(
            @PathVariable Long id,
            @Valid @RequestBody ReleaseDecisionRequest request,
            @RequestAttribute(ActorContext.REQUEST_ATTR) ActorContext actor
    ) {
        return fdrService.decideRelease(id, request, actor);
    }
}
