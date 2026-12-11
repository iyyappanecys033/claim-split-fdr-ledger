package com.fdrledger.service;

import com.fdrledger.config.AppProperties;
import com.fdrledger.domain.model.LifecycleState;
import com.fdrledger.domain.service.LifecycleStateMachine;
import com.fdrledger.persistence.entity.DeadlineAlertEntity;
import com.fdrledger.persistence.entity.FdrAttestationEntity;
import com.fdrledger.persistence.entity.FdrInstrumentEntity;
import com.fdrledger.persistence.repository.DeadlineAlertRepository;
import com.fdrledger.persistence.repository.FdrAttestationRepository;
import com.fdrledger.persistence.repository.FdrInstrumentRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Service
public class DeadlineAlertScheduler {

    private final FdrInstrumentRepository instrumentRepository;
    private final FdrAttestationRepository attestationRepository;
    private final DeadlineAlertRepository alertRepository;
    private final LifecycleStateMachine stateMachine;
    private final LedgerService ledgerService;
    private final AppProperties properties;

    public DeadlineAlertScheduler(
            FdrInstrumentRepository instrumentRepository,
            FdrAttestationRepository attestationRepository,
            DeadlineAlertRepository alertRepository,
            LifecycleStateMachine stateMachine,
            LedgerService ledgerService,
            AppProperties properties
    ) {
        this.instrumentRepository = instrumentRepository;
        this.attestationRepository = attestationRepository;
        this.alertRepository = alertRepository;
        this.stateMachine = stateMachine;
        this.ledgerService = ledgerService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "60000")
    @Transactional
    public void evaluateDeadlines() {
        LocalDate today = LocalDate.now();
        int windowDays = properties.lifecycle().expiringSoonDays();
        List<FdrInstrumentEntity> instruments = instrumentRepository.findAll();

        for (FdrInstrumentEntity inst : instruments) {
            FdrAttestationEntity att = attestationRepository
                    .findTopByInstrumentIdOrderByAsOfTsDesc(inst.getId())
                    .orElse(null);
            if (att == null) {
                continue;
            }

            LifecycleState current = inst.getLifecycleState();
            LifecycleState next = stateMachine.evaluateTimeBasedState(current, att.getMaturityDate(), today, windowDays);
            if (next != current) {
                inst.setLifecycleState(next);
                instrumentRepository.save(inst);
                ledgerService.append(inst.getId(), "LIFECYCLE_TIME_TRANSITION", Map.of(
                        "from", current.name(),
                        "to", next.name(),
                        "maturityDate", att.getMaturityDate().toString()
                ));
            }

            if (next == LifecycleState.EXPIRING_SOON || next == LifecycleState.MATURED) {
                String ruleCode = next == LifecycleState.MATURED ? "MATURITY_REACHED" : "EXPIRING_WITHIN_WINDOW";
                boolean exists = alertRepository.existsByInstrumentIdAndRuleCodeAndAttestedMaturityDate(
                        inst.getId(), ruleCode, att.getMaturityDate()
                );
                if (!exists) {
                    DeadlineAlertEntity alert = new DeadlineAlertEntity();
                    alert.setInstrumentId(inst.getId());
                    alert.setRuleCode(ruleCode);
                    alert.setAttestedMaturityDate(att.getMaturityDate());
                    alertRepository.save(alert);
                }
            }
        }
    }
}
