package com.fdrledger.persistence.repository;

import com.fdrledger.domain.model.ReleaseGovernanceStatus;
import com.fdrledger.persistence.entity.ReleaseGovernanceCaseEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReleaseGovernanceCaseRepository extends JpaRepository<ReleaseGovernanceCaseEntity, Long> {
    Optional<ReleaseGovernanceCaseEntity> findTopByInstrumentIdOrderByIdDesc(Long instrumentId);
    Optional<ReleaseGovernanceCaseEntity> findTopByInstrumentIdAndStatusOrderByIdDesc(Long instrumentId, ReleaseGovernanceStatus status);
}
