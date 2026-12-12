package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.InstitutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InstitutionRepository extends JpaRepository<InstitutionEntity, Long> {
    Optional<InstitutionEntity> findByCode(String code);
}
