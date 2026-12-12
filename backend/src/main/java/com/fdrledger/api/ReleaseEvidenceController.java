package com.fdrledger.api;

import com.fdrledger.service.ReleaseEvidenceService;
import com.fdrledger.service.ReleaseEvidenceService.MachineBankEvidenceRequest;
import com.fdrledger.service.ReleaseEvidenceService.ReleaseEvidenceView;
import com.fdrledger.service.ReleaseEvidenceService.SubmitEvidenceRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
public class ReleaseEvidenceController {

    public record SubmitEvidenceBody(
            @NotBlank String evidenceType,
            @NotBlank String payloadDigest,
            String notes,
            Instant expiresAt
    ) {}

    public record MachineBankEvidenceBody(
            @NotNull Long instrumentId,
            @NotBlank String bankCode,
            @NotBlank String evidenceType,
            @NotBlank String payloadDigest,
            String notes,
            Instant expiresAt
    ) {}

    public record RevokeEvidenceBody(String reason) {}

    private final ReleaseEvidenceService evidenceService;

    public ReleaseEvidenceController(ReleaseEvidenceService evidenceService) {
        this.evidenceService = evidenceService;
    }

    @GetMapping("/api/fdrs/{id}/release-evidence")
    public List<ReleaseEvidenceView> list(@PathVariable Long id, HttpSession session) {
        return evidenceService.listForInstrument(id, session);
    }

    @PostMapping("/api/fdrs/{id}/release-evidence")
    @ResponseStatus(HttpStatus.CREATED)
    public ReleaseEvidenceView submitByUser(
            @PathVariable Long id,
            @Valid @RequestBody SubmitEvidenceBody body,
            HttpSession session
    ) {
        return evidenceService.submitByAuthenticatedUser(
                id,
                new SubmitEvidenceRequest(body.evidenceType(), body.payloadDigest(), body.notes(), body.expiresAt()),
                session
        );
    }

    @PostMapping("/api/fdrs/{id}/release-evidence/{evidenceId}/revoke")
    public ReleaseEvidenceView revoke(
            @PathVariable Long id,
            @PathVariable Long evidenceId,
            @RequestBody(required = false) RevokeEvidenceBody body,
            HttpSession session
    ) {
        return evidenceService.revoke(id, evidenceId, body != null ? body.reason() : null, session);
    }

    @PostMapping("/api/bank/release-evidence")
    @ResponseStatus(HttpStatus.CREATED)
    public ReleaseEvidenceView submitByMachineBank(
            @Valid @RequestBody MachineBankEvidenceBody body,
            @RequestHeader(value = "X-Bank-Key-Id", required = false) String bankKeyId,
            @RequestHeader(value = "X-Attestation-Signature", required = false) String signature,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Signed-Timestamp", required = false) String signedTimestamp
    ) {
        return evidenceService.submitByMachineBank(
                new MachineBankEvidenceRequest(
                        body.instrumentId(),
                        body.bankCode(),
                        body.evidenceType(),
                        body.payloadDigest(),
                        body.notes(),
                        body.expiresAt()
                ),
                bankKeyId,
                signature,
                idempotencyKey,
                signedTimestamp
        );
    }
}
