package com.fdrledger.domain.service;

import com.fdrledger.domain.model.AttestedStatus;
import com.fdrledger.domain.model.DiscrepancyCode;
import com.fdrledger.domain.service.DiscrepancyEngine.AttestationSnapshot;
import com.fdrledger.domain.service.DiscrepancyEngine.ClaimSnapshot;
import com.fdrledger.domain.service.DiscrepancyEngine.DiscrepancyItem;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiscrepancyEngineTest {

    private final DiscrepancyEngine engine = new DiscrepancyEngine();

    @Test
    void missingAttestationWhenAttestationIsNull() {
        ClaimSnapshot claim = new ClaimSnapshot("HDFC", 500_000L, LocalDate.of(2027, 6, 1));
        List<DiscrepancyItem> result = engine.evaluate(claim, null);

        assertThat(result).extracting(DiscrepancyItem::code)
                .containsExactly(DiscrepancyCode.MISSING_ATTESTATION);
    }

    @Test
    void detectsAmountMaturityBankAndStatusMismatches() {
        ClaimSnapshot claim = new ClaimSnapshot("HDFC", 500_000L, LocalDate.of(2027, 6, 1));
        AttestationSnapshot attestation = new AttestationSnapshot(
                "ICIC",
                400_000L,
                LocalDate.of(2027, 5, 1),
                AttestedStatus.SUSPENDED
        );

        List<DiscrepancyItem> result = engine.evaluate(claim, attestation);

        assertThat(result).extracting(DiscrepancyItem::code)
                .containsExactlyInAnyOrder(
                        DiscrepancyCode.STATUS_NOT_ACTIVE,
                        DiscrepancyCode.AMOUNT_MISMATCH,
                        DiscrepancyCode.MATURITY_MISMATCH,
                        DiscrepancyCode.BANK_MISMATCH
                );
    }

    @Test
    void zeroDiscrepanciesWhenClaimMatchesActiveAttestation() {
        ClaimSnapshot claim = new ClaimSnapshot("hdfc", 500_000L, LocalDate.of(2027, 6, 1));
        AttestationSnapshot attestation = new AttestationSnapshot(
                "HDFC",
                500_000L,
                LocalDate.of(2027, 6, 1),
                AttestedStatus.ACTIVE
        );

        assertThat(engine.evaluate(claim, attestation)).isEmpty();
    }
}
