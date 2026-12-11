package com.fdrledger.domain.service;

import com.fdrledger.domain.model.AttestedStatus;
import com.fdrledger.domain.model.LifecycleState;

import java.time.LocalDate;

/**
 * Pure state machine reading only attested state and explicit release/approval gates.
 */
public class LifecycleStateMachine {

    public LifecycleState onAttestationAccepted(
            LifecycleState currentState,
            AttestedStatus incomingStatus,
            LocalDate incomingMaturityDate,
            LocalDate previousMaturityDate,
            LocalDate today,
            int expiringSoonWindowDays
    ) {
        if (currentState == LifecycleState.RELEASED) {
            return LifecycleState.RELEASED;
        }

        LifecycleState next = currentState;

        if (currentState == LifecycleState.UNATTESTED && incomingStatus == AttestedStatus.ACTIVE) {
            next = LifecycleState.ACTIVE;
        } else if ((currentState == LifecycleState.ACTIVE
                || currentState == LifecycleState.EXPIRING_SOON
                || currentState == LifecycleState.MATURED)
                && previousMaturityDate != null
                && incomingMaturityDate.isAfter(previousMaturityDate)) {
            next = LifecycleState.RENEWED;
        }

        if (next == LifecycleState.ACTIVE || next == LifecycleState.EXPIRING_SOON || next == LifecycleState.RENEWED) {
            return evaluateTimeBasedState(next, incomingMaturityDate, today, expiringSoonWindowDays);
        }

        return next;
    }

    public LifecycleState evaluateTimeBasedState(
            LifecycleState currentState,
            LocalDate attestedMaturityDate,
            LocalDate today,
            int expiringSoonWindowDays
    ) {
        if (attestedMaturityDate == null) {
            return currentState;
        }
        if (currentState == LifecycleState.ACTIVE
                || currentState == LifecycleState.EXPIRING_SOON
                || currentState == LifecycleState.RENEWED) {
            if (!today.isBefore(attestedMaturityDate)) {
                return LifecycleState.MATURED;
            }
            if (!today.isBefore(attestedMaturityDate.minusDays(expiringSoonWindowDays))) {
                return LifecycleState.EXPIRING_SOON;
            }
        }
        return currentState;
    }

    public LifecycleState onReleaseRequested(LifecycleState currentState) {
        if (currentState == LifecycleState.ACTIVE
                || currentState == LifecycleState.EXPIRING_SOON
                || currentState == LifecycleState.MATURED
                || currentState == LifecycleState.RENEWED) {
            return LifecycleState.RELEASE_REQUESTED;
        }
        return currentState;
    }

    public boolean canRelease(
            LifecycleState currentState,
            boolean hasAcceptedAttestation,
            int openDiscrepancyCount
    ) {
        return currentState == LifecycleState.RELEASE_REQUESTED
                && hasAcceptedAttestation
                && openDiscrepancyCount == 0;
    }
}
