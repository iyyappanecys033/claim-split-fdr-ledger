package com.fdrledger.api;

import com.fdrledger.service.BankVerifierService;
import com.fdrledger.service.BankVerifierService.BankVerifierProvisionResult;
import com.fdrledger.service.BankVerifierService.BankVerifierView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/bank-verifiers")
public class BankVerifierController {

    public record ProvisionBankVerifierRequest(
            @NotBlank String bankCode,
            @NotBlank String keyId,
            String hmacSecret,
            Instant validFrom,
            Instant validUntil
    ) {}

    public record RotateBankVerifierRequest(
            @NotBlank String newKeyId,
            Integer overlapHours
    ) {}

    private final BankVerifierService bankVerifierService;

    public BankVerifierController(BankVerifierService bankVerifierService) {
        this.bankVerifierService = bankVerifierService;
    }

    @GetMapping
    public List<BankVerifierView> list() {
        return bankVerifierService.listAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BankVerifierProvisionResult provision(@Valid @RequestBody ProvisionBankVerifierRequest req) {
        return bankVerifierService.provision(
                req.bankCode(),
                req.keyId(),
                req.hmacSecret(),
                req.validFrom(),
                req.validUntil()
        );
    }

    @PostMapping("/{keyId}/rotate")
    public BankVerifierProvisionResult rotate(
            @PathVariable String keyId,
            @Valid @RequestBody RotateBankVerifierRequest req
    ) {
        return bankVerifierService.rotate(keyId, req.newKeyId(), req.overlapHours());
    }

    @PostMapping("/{keyId}/revoke")
    public BankVerifierView revoke(@PathVariable String keyId) {
        return bankVerifierService.revoke(keyId);
    }
}
