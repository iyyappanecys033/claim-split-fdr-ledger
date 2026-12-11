package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.DecisionLedgerEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DecisionLedgerRepository extends JpaRepository<DecisionLedgerEntity, Long> {
    Optional<DecisionLedgerEntity> findTopByOrderByIdDesc();
    List<DecisionLedgerEntity> findAllByOrderByIdAsc();
}
