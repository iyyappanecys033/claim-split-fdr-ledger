package com.fdrledger.service;

import com.fdrledger.api.dto.ApiDtos.LedgerEntryResponse;
import com.fdrledger.api.dto.ApiDtos.LedgerVerifyResponse;
import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.persistence.entity.DecisionLedgerEntity;
import com.fdrledger.persistence.entity.LedgerHeadEntity;
import com.fdrledger.persistence.repository.DecisionLedgerRepository;
import com.fdrledger.persistence.repository.LedgerHeadRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class LedgerService {

    private static final int LEDGER_HEAD_ID = 1;

    private final DecisionLedgerRepository ledgerRepository;
    private final LedgerHeadRepository ledgerHeadRepository;
    private final CanonicalJsonService canonicalJsonService;

    public LedgerService(
            DecisionLedgerRepository ledgerRepository,
            LedgerHeadRepository ledgerHeadRepository,
            CanonicalJsonService canonicalJsonService
    ) {
        this.ledgerRepository = ledgerRepository;
        this.ledgerHeadRepository = ledgerHeadRepository;
        this.canonicalJsonService = canonicalJsonService;
    }

    @Transactional
    public DecisionLedgerEntity append(Long instrumentId, String eventType, Object eventPayload) {
        LedgerHeadEntity head = ledgerHeadRepository.findByIdForUpdate(LEDGER_HEAD_ID)
                .orElseThrow(() -> new IllegalStateException("ledger_head row (id=1) is missing"));

        String prevHash = head.getLastHash();
        String payloadJson = canonicalJsonService.toCanonicalJson(eventPayload);
        String entryHash = canonicalJsonService.computeLedgerEntryHash(prevHash, payloadJson);

        DecisionLedgerEntity entry = new DecisionLedgerEntity();
        entry.setInstrumentId(instrumentId);
        entry.setEventType(eventType);
        entry.setPayloadJson(payloadJson);
        entry.setPrevHash(prevHash);
        entry.setEntryHash(entryHash);
        DecisionLedgerEntity saved = ledgerRepository.save(entry);

        head.setLastHash(entryHash);
        ledgerHeadRepository.save(head);
        return saved;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DecisionLedgerEntity appendInNewTransaction(Long instrumentId, String eventType, Object eventPayload) {
        return append(instrumentId, eventType, eventPayload);
    }

    @Transactional(readOnly = true)
    public LedgerVerifyResponse verifyChain() {
        List<DecisionLedgerEntity> entries = ledgerRepository.findAllByOrderByIdAsc();
        String expectedPrev = CanonicalJsonService.GENESIS_HASH;
        long checked = 0;

        for (DecisionLedgerEntity entry : entries) {
            checked++;
            String recomputed = canonicalJsonService.computeLedgerEntryHash(expectedPrev, entry.getPayloadJson());
            if (!expectedPrev.equals(entry.getPrevHash()) || !recomputed.equals(entry.getEntryHash())) {
                return new LedgerVerifyResponse(false, checked, entry.getId());
            }
            expectedPrev = entry.getEntryHash();
        }
        return new LedgerVerifyResponse(true, checked, null);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntryResponse> listAll() {
        return ledgerRepository.findAllByOrderByIdAsc().stream()
                .map(e -> new LedgerEntryResponse(
                        e.getId(),
                        e.getInstrumentId(),
                        e.getEventType(),
                        e.getPayloadJson(),
                        e.getPrevHash(),
                        e.getEntryHash(),
                        e.getCreatedAt()
                ))
                .toList();
    }
}
