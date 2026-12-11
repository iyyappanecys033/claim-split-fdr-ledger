package com.fdrledger.api;

import com.fdrledger.api.dto.ApiDtos.LedgerEntryResponse;
import com.fdrledger.api.dto.ApiDtos.LedgerVerifyResponse;
import com.fdrledger.service.LedgerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/ledger")
public class LedgerController {

    private final LedgerService ledgerService;

    public LedgerController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @GetMapping("/verify")
    public LedgerVerifyResponse verify() {
        return ledgerService.verifyChain();
    }

    @GetMapping
    public List<LedgerEntryResponse> list() {
        return ledgerService.listAll();
    }
}
