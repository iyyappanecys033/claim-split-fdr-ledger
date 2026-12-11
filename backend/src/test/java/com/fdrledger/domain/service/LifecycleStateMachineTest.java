package com.fdrledger.domain.service;

import com.fdrledger.domain.model.AttestedStatus;
import com.fdrledger.domain.model.LifecycleState;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class LifecycleStateMachineTest {

    private final LifecycleStateMachine sm = new LifecycleStateMachine();

    @Test
    void unattestedTransitionsToActiveOnActiveAttestation() {
        LocalDate today = LocalDate.of(2026, 12, 10);
        LifecycleState next = sm.onAttestationAccepted(
                LifecycleState.UNATTESTED,
                AttestedStatus.ACTIVE,
                LocalDate.of(2027, 6, 10),
                null,
                today,
                30
        );
        assertThat(next).isEqualTo(LifecycleState.ACTIVE);
    }

    @Test
    void activeTransitionsToExpiringSoonAndMaturedBasedOnDates() {
        LocalDate maturity = LocalDate.of(2027, 1, 5);
        assertThat(sm.evaluateTimeBasedState(
                LifecycleState.ACTIVE, maturity, LocalDate.of(2026, 12, 10), 30
        )).isEqualTo(LifecycleState.EXPIRING_SOON);

        assertThat(sm.evaluateTimeBasedState(
                LifecycleState.EXPIRING_SOON, maturity, LocalDate.of(2027, 1, 5), 30
        )).isEqualTo(LifecycleState.MATURED);
    }

    @Test
    void maturedTransitionsToRenewedWhenMaturityExtends() {
        LifecycleState next = sm.onAttestationAccepted(
                LifecycleState.MATURED,
                AttestedStatus.ACTIVE,
                LocalDate.of(2028, 1, 5),
                LocalDate.of(2027, 1, 5),
                LocalDate.of(2027, 1, 6),
                30
        );
        assertThat(next).isEqualTo(LifecycleState.RENEWED);
    }

    @Test
    void releaseGateRequiresReleaseRequestedAttestationAndZeroDiscrepancies() {
        assertThat(sm.canRelease(LifecycleState.RELEASE_REQUESTED, true, 0)).isTrue();
        assertThat(sm.canRelease(LifecycleState.RELEASE_REQUESTED, true, 1)).isFalse();
        assertThat(sm.canRelease(LifecycleState.ACTIVE, true, 0)).isFalse();
        assertThat(sm.canRelease(LifecycleState.RELEASE_REQUESTED, false, 0)).isFalse();
    }
}
