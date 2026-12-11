package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.FdrAttestationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FdrAttestationRepository extends JpaRepository<FdrAttestationEntity, Long> {
    Optional<FdrAttestationEntity> findByIdempotencyKey(String idempotencyKey);
    Optional<FdrAttestationEntity> findTopByInstrumentIdOrderByAsOfTsDesc(Long instrumentId);
}
