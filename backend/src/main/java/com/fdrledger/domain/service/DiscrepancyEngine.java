package com.fdrledger.domain.service;

import com.fdrledger.domain.model.AttestedStatus;
import com.fdrledger.domain.model.DiscrepancyCode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure domain service that computes field-level discrepancies between the latest claim and latest attestation.
 */
public class DiscrepancyEngine {

    public record ClaimSnapshot(
            String bankCode,
            long amountPaise,
            LocalDate maturityDate
    ) {}

    public record AttestationSnapshot(
            String bankCode,
            long amountPaise,
            LocalDate maturityDate,
            AttestedStatus status
    ) {}

    public record DiscrepancyItem(
            DiscrepancyCode code,
            String claimedVal,
            String attestedVal
    ) {}

    public List<DiscrepancyItem> evaluate(ClaimSnapshot claim, AttestationSnapshot attestation) {
        List<DiscrepancyItem> items = new ArrayList<>();
        if (attestation == null) {
            items.add(new DiscrepancyItem(
                    DiscrepancyCode.MISSING_ATTESTATION,
                    claim != null ? String.valueOf(claim.amountPaise()) : null,
                    null
            ));
            return items;
        }

        if (attestation.status() != AttestedStatus.ACTIVE && attestation.status() != AttestedStatus.RENEWED) {
            items.add(new DiscrepancyItem(
                    DiscrepancyCode.STATUS_NOT_ACTIVE,
                    claim != null ? "ACTIVE" : null,
                    attestation.status().name()
            ));
        }

        if (claim == null) {
            return items;
        }

        if (claim.amountPaise() != attestation.amountPaise()) {
            items.add(new DiscrepancyItem(
                    DiscrepancyCode.AMOUNT_MISMATCH,
                    String.valueOf(claim.amountPaise()),
                    String.valueOf(attestation.amountPaise())
            ));
        }

        if (!Objects.equals(claim.maturityDate(), attestation.maturityDate())) {
            items.add(new DiscrepancyItem(
                    DiscrepancyCode.MATURITY_MISMATCH,
                    String.valueOf(claim.maturityDate()),
                    String.valueOf(attestation.maturityDate())
            ));
        }

        if (!Objects.equals(normalizeCode(claim.bankCode()), normalizeCode(attestation.bankCode()))) {
            items.add(new DiscrepancyItem(
                    DiscrepancyCode.BANK_MISMATCH,
                    claim.bankCode(),
                    attestation.bankCode()
            ));
        }

        return items;
    }

    private static String normalizeCode(String value) {
        return value == null ? null : value.strip().toUpperCase();
    }
}
