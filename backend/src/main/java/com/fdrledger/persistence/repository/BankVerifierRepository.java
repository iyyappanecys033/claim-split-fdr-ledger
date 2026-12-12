package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.BankVerifierEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BankVerifierRepository extends JpaRepository<BankVerifierEntity, Long> {
    Optional<BankVerifierEntity> findByKeyId(String keyId);
    boolean existsByKeyId(String keyId);
    List<BankVerifierEntity> findAllByOrderByIdDesc();
}
