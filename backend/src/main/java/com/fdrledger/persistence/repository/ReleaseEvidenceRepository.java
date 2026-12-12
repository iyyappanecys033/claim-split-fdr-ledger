package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.ReleaseEvidenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReleaseEvidenceRepository extends JpaRepository<ReleaseEvidenceEntity, Long> {
    List<ReleaseEvidenceEntity> findByInstrumentIdOrderByIdDesc(Long instrumentId);
    Optional<ReleaseEvidenceEntity> findByIdAndInstrumentId(Long id, Long instrumentId);
    Optional<ReleaseEvidenceEntity> findByIdempotencyKey(String idempotencyKey);
}
