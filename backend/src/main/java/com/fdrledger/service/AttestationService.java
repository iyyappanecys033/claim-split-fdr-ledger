package com.fdrledger.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fdrledger.api.dto.ApiDtos.AttestationRequest;
import com.fdrledger.api.dto.ApiDtos.AttestationResponse;
import com.fdrledger.api.dto.ApiDtos.DiscrepancyResponse;
import com.fdrledger.config.AppProperties;
import com.fdrledger.domain.model.LifecycleState;
import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.domain.service.LifecycleStateMachine;
import com.fdrledger.persistence.entity.FdrAttestationEntity;
import com.fdrledger.persistence.entity.FdrInstrumentEntity;
import com.fdrledger.persistence.repository.FdrAttestationRepository;
import com.fdrledger.persistence.repository.FdrInstrumentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AttestationService {

    private final FdrInstrumentRepository instrumentRepository;
    private final FdrAttestationRepository attestationRepository;
    private final DiscrepancySyncService discrepancySyncService;
    private final LedgerService ledgerService;
    private final CanonicalJsonService canonicalJsonService;
    private final LifecycleStateMachine stateMachine;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final BankVerifierService bankVerifierService;

    public AttestationService(
            FdrInstrumentRepository instrumentRepository,
            FdrAttestationRepository attestationRepository,
            DiscrepancySyncService discrepancySyncService,
            LedgerService ledgerService,
            CanonicalJsonService canonicalJsonService,
            LifecycleStateMachine stateMachine,
            AppProperties properties,
            ObjectMapper objectMapper,
            BankVerifierService bankVerifierService
    ) {
        this.instrumentRepository = instrumentRepository;
        this.attestationRepository = attestationRepository;
        this.discrepancySyncService = discrepancySyncService;
        this.ledgerService = ledgerService;
        this.canonicalJsonService = canonicalJsonService;
        this.stateMachine = stateMachine;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.bankVerifierService = bankVerifierService;
    }

    @Transactional
    public AttestationResponse ingest(
            AttestationRequest req,
            String bankKeyId,
            String signatureHeader,
            String idempotencyKey
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Missing Idempotency-Key", "Idempotency-Key header is required");
        }

        String canonicalPayload = canonicalJsonService.toCanonicalJson(req);
        boolean demoEnabled = properties.auth() != null && properties.auth().demoEnabled();
        if (bankKeyId != null && !bankKeyId.isBlank()) {
            bankVerifierService.authenticateSignedPayload(bankKeyId, req.bankCode(), canonicalPayload, signatureHeader);
        } else if (demoEnabled) {
            String secret = properties.attestation().hmacSecret();
            if (!canonicalJsonService.verifyHmacSha256(secret, canonicalPayload, signatureHeader)) {
                throw new DomainException(HttpStatus.UNAUTHORIZED, "Invalid Signature", "Attestation HMAC-SHA256 signature verification failed");
            }
        } else {
            throw new DomainException(HttpStatus.UNAUTHORIZED, "Unauthorized", "X-Bank-Key-Id header is required");
        }

        Optional<FdrAttestationEntity> existingByKey = attestationRepository.findByIdempotencyKey(idempotencyKey.strip());
        if (existingByKey.isPresent()) {
            return deserializeOutcome(existingByKey.get().getStoredOutcomeJson());
        }

        FdrInstrumentEntity instrument = instrumentRepository.findById(req.instrumentId())
                .orElseThrow(() -> new DomainException(
                        HttpStatus.NOT_FOUND,
                        "Instrument Not Found",
                        "No FDR instrument with id=" + req.instrumentId()
                ));

        Optional<FdrAttestationEntity> latestOpt = attestationRepository.findTopByInstrumentIdOrderByAsOfTsDesc(req.instrumentId());
        if (latestOpt.isPresent() && !req.asOfTs().isAfter(latestOpt.get().getAsOfTs())) {
            ledgerService.appendInNewTransaction(req.instrumentId(), "ATTESTATION_REJECTED_STALE", Map.of(
                    "incomingAsOfTs", req.asOfTs().toString(),
                    "currentAsOfTs", latestOpt.get().getAsOfTs().toString(),
                    "idempotencyKey", idempotencyKey.strip()
            ));
            throw new DomainException(
                    HttpStatus.CONFLICT,
                    "Stale Attestation",
                    "Incoming as_of_ts (" + req.asOfTs() + ") is not newer than current (" + latestOpt.get().getAsOfTs() + ")"
            );
        }

        LocalDate previousMaturity = latestOpt.map(FdrAttestationEntity::getMaturityDate).orElse(null);
        LifecycleState nextState = stateMachine.onAttestationAccepted(
                instrument.getLifecycleState(),
                req.attestedStatus(),
                req.maturityDate(),
                previousMaturity,
                LocalDate.now(),
                properties.lifecycle().expiringSoonDays()
        );

        FdrAttestationEntity attestation = new FdrAttestationEntity();
        attestation.setInstrumentId(req.instrumentId());
        attestation.setIdempotencyKey(idempotencyKey.strip());
        attestation.setAsOfTs(req.asOfTs());
        attestation.setBankCode(req.bankCode().strip().toUpperCase());
        attestation.setAmountPaise(req.amountPaise());
        attestation.setIssueDate(req.issueDate());
        attestation.setMaturityDate(req.maturityDate());
        attestation.setAttestedStatus(req.attestedStatus());
        attestation.setPayloadDigest(canonicalJsonService.sha256Hex(canonicalPayload));
        attestation.setStoredOutcomeJson("{}");
        attestation = attestationRepository.save(attestation);

        instrument.setLifecycleState(nextState);
        instrumentRepository.save(instrument);

        List<DiscrepancyResponse> discrepancies = discrepancySyncService.recompute(req.instrumentId());

        ledgerService.append(req.instrumentId(), "ATTESTATION_ACCEPTED", Map.of(
                "attestationId", attestation.getId(),
                "asOfTs", req.asOfTs().toString(),
                "amountPaise", req.amountPaise(),
                "maturityDate", req.maturityDate().toString(),
                "lifecycleState", nextState.name(),
                "idempotencyKey", idempotencyKey.strip()
        ));

        AttestationResponse freshResponse = new AttestationResponse(
                attestation.getId(),
                req.instrumentId(),
                attestation.getIdempotencyKey(),
                nextState,
                discrepancies,
                false
        );

        attestation.setStoredOutcomeJson(serializeOutcome(freshResponse));
        attestationRepository.save(attestation);
        return freshResponse;
    }

    private String serializeOutcome(AttestationResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize attestation outcome", e);
        }
    }

    private AttestationResponse deserializeOutcome(String json) {
        try {
            AttestationResponse stored = objectMapper.readValue(json, AttestationResponse.class);
            return new AttestationResponse(
                    stored.attestationId(),
                    stored.instrumentId(),
                    stored.idempotencyKey(),
                    stored.lifecycleState(),
                    stored.discrepancies(),
                    true
            );
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize stored attestation outcome", e);
        }
    }
}
