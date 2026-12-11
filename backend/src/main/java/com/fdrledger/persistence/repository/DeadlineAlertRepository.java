package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.DeadlineAlertEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

public interface DeadlineAlertRepository extends JpaRepository<DeadlineAlertEntity, Long> {
    boolean existsByInstrumentIdAndRuleCodeAndAttestedMaturityDate(
            Long instrumentId,
            String ruleCode,
            LocalDate attestedMaturityDate
    );
}
