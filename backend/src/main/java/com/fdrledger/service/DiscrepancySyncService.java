package com.fdrledger.service;

import com.fdrledger.api.dto.ApiDtos.DiscrepancyResponse;
import com.fdrledger.domain.service.DiscrepancyEngine;
import com.fdrledger.domain.service.DiscrepancyEngine.AttestationSnapshot;
import com.fdrledger.domain.service.DiscrepancyEngine.ClaimSnapshot;
import com.fdrledger.domain.service.DiscrepancyEngine.DiscrepancyItem;
import com.fdrledger.persistence.entity.FdrAttestationEntity;
import com.fdrledger.persistence.entity.FdrClaimEntity;
import com.fdrledger.persistence.entity.FdrDiscrepancyEntity;
import com.fdrledger.persistence.repository.FdrAttestationRepository;
import com.fdrledger.persistence.repository.FdrClaimRepository;
import com.fdrledger.persistence.repository.FdrDiscrepancyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class DiscrepancySyncService {

    private final FdrClaimRepository claimRepository;
    private final FdrAttestationRepository attestationRepository;
    private final FdrDiscrepancyRepository discrepancyRepository;
    private final DiscrepancyEngine discrepancyEngine;

    public DiscrepancySyncService(
            FdrClaimRepository claimRepository,
            FdrAttestationRepository attestationRepository,
            FdrDiscrepancyRepository discrepancyRepository,
            DiscrepancyEngine discrepancyEngine
    ) {
        this.claimRepository = claimRepository;
        this.attestationRepository = attestationRepository;
        this.discrepancyRepository = discrepancyRepository;
        this.discrepancyEngine = discrepancyEngine;
    }

    @Transactional
    public List<DiscrepancyResponse> recompute(Long instrumentId) {
        ClaimSnapshot claimSnap = claimRepository.findTopByInstrumentIdOrderByClaimVersionDesc(instrumentId)
                .map(c -> new ClaimSnapshot(c.getBankCode(), c.getAmountPaise(), c.getMaturityDate()))
                .orElse(null);

        AttestationSnapshot attSnap = attestationRepository.findTopByInstrumentIdOrderByAsOfTsDesc(instrumentId)
                .map(a -> new AttestationSnapshot(a.getBankCode(), a.getAmountPaise(), a.getMaturityDate(), a.getAttestedStatus()))
                .orElse(null);

        Instant now = Instant.now();
        List<FdrDiscrepancyEntity> existingOpen = discrepancyRepository
                .findByInstrumentIdAndResolvedAtIsNullOrderByIdAsc(instrumentId);
        for (FdrDiscrepancyEntity open : existingOpen) {
            open.setResolvedAt(now);
        }
        discrepancyRepository.saveAll(existingOpen);

        List<DiscrepancyItem> computed = discrepancyEngine.evaluate(claimSnap, attSnap);
        List<FdrDiscrepancyEntity> toSave = computed.stream().map(item -> {
            FdrDiscrepancyEntity entity = new FdrDiscrepancyEntity();
            entity.setInstrumentId(instrumentId);
            entity.setCode(item.code());
            entity.setClaimedVal(item.claimedVal());
            entity.setAttestedVal(item.attestedVal());
            return entity;
        }).toList();
        discrepancyRepository.saveAll(toSave);

        return computed.stream()
                .map(i -> new DiscrepancyResponse(i.code(), i.claimedVal(), i.attestedVal()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DiscrepancyResponse> getOpenDiscrepancies(Long instrumentId) {
        return discrepancyRepository.findByInstrumentIdAndResolvedAtIsNullOrderByIdAsc(instrumentId).stream()
                .map(d -> new DiscrepancyResponse(d.getCode(), d.getClaimedVal(), d.getAttestedVal()))
                .toList();
    }
}
