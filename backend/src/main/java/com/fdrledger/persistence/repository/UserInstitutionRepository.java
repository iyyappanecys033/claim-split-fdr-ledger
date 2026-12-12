package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.UserInstitutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserInstitutionRepository extends JpaRepository<UserInstitutionEntity, Long> {
    List<UserInstitutionEntity> findByUserIdAndStatus(Long userId, String status);
    List<UserInstitutionEntity> findByUserIdAndStatusAndRevokedAtIsNull(Long userId, String status);
    Optional<UserInstitutionEntity> findByUserIdAndInstitutionId(Long userId, Long institutionId);
    boolean existsByUserIdAndInstitutionIdAndStatusAndRevokedAtIsNull(Long userId, Long institutionId, String status);
}
