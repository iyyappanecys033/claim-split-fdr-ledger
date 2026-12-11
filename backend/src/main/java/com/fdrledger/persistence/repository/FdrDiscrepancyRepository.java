package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.FdrDiscrepancyEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FdrDiscrepancyRepository extends JpaRepository<FdrDiscrepancyEntity, Long> {
    List<FdrDiscrepancyEntity> findByInstrumentIdAndResolvedAtIsNullOrderByIdAsc(Long instrumentId);
}
