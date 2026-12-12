package com.fdrledger.api;

import com.fdrledger.api.dto.ApiDtos.*;
import com.fdrledger.config.ActorContext;
import com.fdrledger.service.DocumentExtractionService;
import com.fdrledger.service.FdrService;
import jakarta.servlet.http.HttpServletRequest;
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
    public List<InstrumentSummaryResponse> list(HttpServletRequest request) {
        return fdrService.listInstruments(request.getSession(false));
    }

    @PostMapping
    public ResponseEntity<InstrumentSummaryResponse> register(
            @Valid @RequestBody CreateInstrumentRequest request,
            @RequestAttribute(value = ActorContext.REQUEST_ATTR, required = false) ActorContext actor,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(fdrService.registerInstrument(request, actor, httpRequest.getSession(false)));
    }

    @GetMapping("/{id}")
    public InstrumentDetailResponse getDetail(@PathVariable Long id, HttpServletRequest request) {
        return fdrService.getInstrumentDetail(id, request.getSession(false));
    }

    @PostMapping(value = "/{id}/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentUploadResponse> uploadDocument(
            @PathVariable Long id,
            @RequestPart("file") MultipartFile file,
            @RequestAttribute(value = ActorContext.REQUEST_ATTR, required = false) ActorContext actor,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(extractionService.handleUpload(id, file, actor, httpRequest.getSession(false)));
    }

    @PostMapping("/{id}/claims")
    public ResponseEntity<ClaimResponse> submitClaim(
            @PathVariable Long id,
            @Valid @RequestBody SubmitClaimRequest request,
            @RequestAttribute(value = ActorContext.REQUEST_ATTR, required = false) ActorContext actor,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(fdrService.submitManualClaim(id, request, actor, httpRequest.getSession(false)));
    }

    @PostMapping("/{id}/release-request")
    public InstrumentSummaryResponse requestRelease(
            @PathVariable Long id,
            @RequestBody(required = false) ReleaseRequestBody body,
            @RequestAttribute(value = ActorContext.REQUEST_ATTR, required = false) ActorContext actor,
            HttpServletRequest httpRequest
    ) {
        return fdrService.requestRelease(id, body, actor, httpRequest.getSession(false));
    }

    @PostMapping("/{id}/release-review")
    public InstrumentSummaryResponse reviewRelease(
            @PathVariable Long id,
            @Valid @RequestBody ReleaseDecisionRequest request,
            HttpServletRequest httpRequest
    ) {
        return fdrService.reviewRelease(id, request, httpRequest.getSession(false));
    }

    @PostMapping("/{id}/release-decision")
    public InstrumentSummaryResponse decideRelease(
            @PathVariable Long id,
            @Valid @RequestBody ReleaseDecisionRequest request,
            @RequestAttribute(value = ActorContext.REQUEST_ATTR, required = false) ActorContext actor,
            HttpServletRequest httpRequest
    ) {
        return fdrService.decideRelease(id, request, actor, httpRequest.getSession(false));
    }
}
