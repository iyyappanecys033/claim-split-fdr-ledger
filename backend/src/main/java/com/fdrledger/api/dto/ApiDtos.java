package com.fdrledger.api.dto;

import com.fdrledger.domain.model.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ApiDtos {

    private ApiDtos() {}

    public record CreateInstrumentRequest(
            @NotBlank String institutionId,
            @NotBlank String fdrRefNo
    ) {}

    public record InstrumentSummaryResponse(
            Long id,
            String institutionId,
            String fdrRefNo,
            LifecycleState lifecycleState,
            ExtractionStatus extractionStatus,
            Instant createdAt
    ) {}

    public record DocumentUploadResponse(
            Long instrumentId,
            ExtractionStatus extractionStatus,
            String storageKey
    ) {}

    public record SubmitClaimRequest(
            String fdrRefNo,
            @NotBlank String bankCode,
            @NotNull @Positive Long amountPaise,
            LocalDate issueDate,
            @NotNull LocalDate maturityDate
    ) {}

    public record ClaimResponse(
            Long id,
            Integer claimVersion,
            String fdrRefNo,
            String bankCode,
            Long amountPaise,
            LocalDate issueDate,
            LocalDate maturityDate,
            ClaimSource source,
            String confidenceJson,
            boolean needsReview,
            String createdBy,
            Instant createdAt
    ) {}

    public record AttestationRequest(
            @NotNull Long instrumentId,
            @NotNull Instant asOfTs,
            @NotBlank String bankCode,
            @NotNull @Positive Long amountPaise,
            LocalDate issueDate,
            @NotNull LocalDate maturityDate,
            @NotNull AttestedStatus attestedStatus
    ) {}

    public record AttestationView(
            Long id,
            String idempotencyKey,
            Instant asOfTs,
            String bankCode,
            Long amountPaise,
            LocalDate issueDate,
            LocalDate maturityDate,
            AttestedStatus attestedStatus,
            String payloadDigest,
            Instant createdAt
    ) {}

    public record DiscrepancyResponse(
            DiscrepancyCode code,
            String claimedVal,
            String attestedVal
    ) {}

    public record AttestationResponse(
            Long attestationId,
            Long instrumentId,
            String idempotencyKey,
            LifecycleState lifecycleState,
            List<DiscrepancyResponse> discrepancies,
            boolean idempotentReplay
    ) {}

    public record ReleaseRequestBody(String reason) {}

    public record ReleaseDecisionRequest(
            @NotNull ReleaseDecisionType decision,
            String reason
    ) {}

    public record ReleaseApprovalView(
            Long id,
            String approverId,
            ReleaseDecisionType decision,
            String reason,
            Instant decidedAt
    ) {}

    public record InstrumentDetailResponse(
            Long id,
            String institutionId,
            String fdrRefNo,
            LifecycleState lifecycleState,
            ExtractionStatus extractionStatus,
            Long version,
            ClaimResponse latestClaim,
            List<ClaimResponse> claimHistory,
            AttestationView latestAttestation,
            List<DiscrepancyResponse> openDiscrepancies,
            List<ReleaseApprovalView> releaseHistory
    ) {}

    public record LedgerVerifyResponse(
            boolean valid,
            long checkedCount,
            Long firstBrokenId
    ) {}

    public record LedgerEntryResponse(
            Long id,
            Long instrumentId,
            String eventType,
            String payloadJson,
            String prevHash,
            String entryHash,
            Instant createdAt
    ) {}
}
