package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.MfaCredentialEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MfaCredentialRepository extends JpaRepository<MfaCredentialEntity, Long> {
    Optional<MfaCredentialEntity> findByUserId(Long userId);
}
