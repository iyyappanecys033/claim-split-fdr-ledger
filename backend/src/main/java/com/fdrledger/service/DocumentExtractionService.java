package com.fdrledger.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fdrledger.api.dto.ApiDtos.DocumentUploadResponse;
import com.fdrledger.api.dto.ApiDtos.SubmitClaimRequest;
import com.fdrledger.config.ActorContext;
import com.fdrledger.config.AppProperties;
import com.fdrledger.domain.model.ClaimSource;
import com.fdrledger.domain.model.ExtractionStatus;
import com.fdrledger.domain.model.Role;
import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.domain.service.UploadValidator;
import com.fdrledger.persistence.entity.FdrInstrumentEntity;
import com.fdrledger.persistence.repository.FdrInstrumentRepository;
import com.fdrledger.security.AuthenticatedPrincipal;
import com.fdrledger.security.TenantAccessService;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class DocumentExtractionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentExtractionService.class);

    private final FdrInstrumentRepository instrumentRepository;
    private final FdrService fdrService;
    private final UploadValidator uploadValidator;
    private final CanonicalJsonService canonicalJsonService;
    private final RestClient extractorRestClient;
    private final AppProperties properties;
    private final TenantAccessService tenantAccessService;

    public DocumentExtractionService(
            FdrInstrumentRepository instrumentRepository,
            FdrService fdrService,
            UploadValidator uploadValidator,
            CanonicalJsonService canonicalJsonService,
            RestClient extractorRestClient,
            AppProperties properties,
            TenantAccessService tenantAccessService
    ) {
        this.instrumentRepository = instrumentRepository;
        this.fdrService = fdrService;
        this.uploadValidator = uploadValidator;
        this.canonicalJsonService = canonicalJsonService;
        this.extractorRestClient = extractorRestClient;
        this.properties = properties;
        this.tenantAccessService = tenantAccessService;
    }

    @PreAuthorize("@authz.hasPermission('FDR_SUBMIT')")
    @Transactional
    public DocumentUploadResponse handleUpload(Long instrumentId, MultipartFile file, ActorContext actor, HttpSession session) {
        AuthenticatedPrincipal principal = tenantAccessService.currentPrincipalOrNull();
        FdrInstrumentEntity instrument;
        if (principal != null) {
            instrument = tenantAccessService.findInstrumentInScopeOrThrow(instrumentId, principal, session);
        } else {
            if (actor == null || actor.role() != Role.INSTITUTION_USER) {
                throw new DomainException(HttpStatus.FORBIDDEN, "Forbidden", "Document upload requires INSTITUTION_USER");
            }
            instrument = fdrService.findInstrumentOrThrow(instrumentId);
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new DomainException(HttpStatus.BAD_REQUEST, "Upload Read Error", "Could not read uploaded file");
        }

        UploadValidator.FileType fileType = uploadValidator.validate(bytes, properties.upload().maxBytes());
        String storageKey = UUID.randomUUID() + fileType.extension();
        storeFileSafely(storageKey, bytes);

        instrument.setDocumentStorageKey(storageKey);
        instrument.setExtractionStatus(ExtractionStatus.DRAFT_PENDING);
        instrumentRepository.save(instrument);

        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document" + fileType.extension();
        triggerAsyncExtraction(instrumentId, originalName, bytes);

        return new DocumentUploadResponse(instrumentId, ExtractionStatus.DRAFT_PENDING, storageKey);
    }

    @Async
    public void triggerAsyncExtraction(Long instrumentId, String filename, byte[] bytes) {
        try {
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("instrument_id", String.valueOf(instrumentId));
            body.add("file", new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return filename;
                }
            });

            ExtractorResponse response = extractorRestClient.post()
                    .uri("/extract")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(ExtractorResponse.class);

            applyExtractionResult(instrumentId, response);
        } catch (Exception ex) {
            log.warn("Extractor sidecar failed for instrumentId={}: {}", instrumentId, ex.getMessage());
            markExtractionFailed(instrumentId);
        }
    }

    @Transactional
    public void applyExtractionResult(Long instrumentId, ExtractorResponse response) {
        if (response == null || response.amountPaise() == null || response.maturityDate() == null) {
            markExtractionFailed(instrumentId);
            return;
        }

        double threshold = properties.extractor().confidenceThreshold();
        Map<String, Object> confidenceMap = new LinkedHashMap<>();
        boolean needsReview = false;

        needsReview |= recordFieldConfidence(confidenceMap, "fdr_ref_no", response.fdrRefNo(), threshold);
        needsReview |= recordFieldConfidence(confidenceMap, "bank_code", response.bankCode(), threshold);
        needsReview |= recordFieldConfidence(confidenceMap, "amount_paise", response.amountPaise(), threshold);
        needsReview |= recordFieldConfidence(confidenceMap, "issue_date", response.issueDate(), threshold);
        needsReview |= recordFieldConfidence(confidenceMap, "maturity_date", response.maturityDate(), threshold);

        long amountPaise = parseLongOrDefault(response.amountPaise().value(), 1L);
        if (amountPaise <= 0) {
            amountPaise = 1L;
            needsReview = true;
        }
        LocalDate maturityDate = parseDateOrDefault(response.maturityDate().value(), LocalDate.now());
        LocalDate issueDate = response.issueDate() != null && response.issueDate().value() != null
                ? parseDateOrDefault(response.issueDate().value(), null)
                : null;
        String bankCode = response.bankCode() != null && response.bankCode().value() != null
                ? String.valueOf(response.bankCode().value())
                : "UNKNOWN";
        String fdrRefNo = response.fdrRefNo() != null && response.fdrRefNo().value() != null
                ? String.valueOf(response.fdrRefNo().value())
                : null;

        SubmitClaimRequest claimReq = new SubmitClaimRequest(fdrRefNo, bankCode, amountPaise, issueDate, maturityDate);
        fdrService.saveClaimRevision(
                instrumentId,
                claimReq,
                ClaimSource.EXTRACTOR,
                canonicalJsonService.toCanonicalJson(confidenceMap),
                needsReview,
                "extractor-worker"
        );

        FdrInstrumentEntity inst = fdrService.findInstrumentOrThrow(instrumentId);
        inst.setExtractionStatus(ExtractionStatus.EXTRACTED);
        instrumentRepository.save(inst);
    }

    @Transactional
    public void markExtractionFailed(Long instrumentId) {
        instrumentRepository.findById(instrumentId).ifPresent(inst -> {
            inst.setExtractionStatus(ExtractionStatus.EXTRACTION_FAILED);
            instrumentRepository.save(inst);
        });
    }

    private void storeFileSafely(String storageKey, byte[] bytes) {
        try {
            Path dir = Path.of(properties.upload().storageDir()).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            Files.write(dir.resolve(storageKey), bytes);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to store uploaded file", e);
        }
    }

    private boolean recordFieldConfidence(
            Map<String, Object> target,
            String fieldName,
            ExtractedFieldDto field,
            double threshold
    ) {
        double conf = field != null ? field.confidence() : 0.0;
        boolean low = conf < threshold;
        target.put(fieldName, Map.of(
                "confidence", conf,
                "status", low ? "NEEDS_REVIEW" : "OK"
        ));
        return low;
    }

    private static long parseLongOrDefault(Object value, long fallback) {
        if (value == null) return fallback;
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static LocalDate parseDateOrDefault(Object value, LocalDate fallback) {
        if (value == null) return fallback;
        try {
            return LocalDate.parse(String.valueOf(value));
        } catch (Exception ex) {
            return fallback;
        }
    }

    public record ExtractedFieldDto(Object value, double confidence) {}

    public record ExtractorResponse(
            @JsonProperty("instrument_id") Long instrumentId,
            @JsonProperty("fdr_ref_no") ExtractedFieldDto fdrRefNo,
            @JsonProperty("bank_code") ExtractedFieldDto bankCode,
            @JsonProperty("amount_paise") ExtractedFieldDto amountPaise,
            @JsonProperty("issue_date") ExtractedFieldDto issueDate,
            @JsonProperty("maturity_date") ExtractedFieldDto maturityDate
    ) {}
}
