package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.FdrInstrumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FdrInstrumentRepository extends JpaRepository<FdrInstrumentEntity, Long> {
    Optional<FdrInstrumentEntity> findByInstitutionIdAndFdrRefNo(String institutionId, String fdrRefNo);
    List<FdrInstrumentEntity> findAllByOrderByIdDesc();
}
