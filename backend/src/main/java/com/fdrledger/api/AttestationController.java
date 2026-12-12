package com.fdrledger.api;

import com.fdrledger.api.dto.ApiDtos.AttestationRequest;
import com.fdrledger.api.dto.ApiDtos.AttestationResponse;
import com.fdrledger.service.AttestationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/attestations")
public class AttestationController {

    private final AttestationService attestationService;

    public AttestationController(AttestationService attestationService) {
        this.attestationService = attestationService;
    }

    @PostMapping
    public AttestationResponse ingest(
            @Valid @RequestBody AttestationRequest request,
            @RequestHeader(value = "X-Bank-Key-Id", required = false) String bankKeyId,
            @RequestHeader(value = "X-Attestation-Signature", required = false) String signature,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        return attestationService.ingest(request, bankKeyId, signature, idempotencyKey);
    }
}
