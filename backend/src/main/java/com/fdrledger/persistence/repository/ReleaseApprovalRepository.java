package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.ReleaseApprovalEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReleaseApprovalRepository extends JpaRepository<ReleaseApprovalEntity, Long> {
    List<ReleaseApprovalEntity> findByInstrumentIdOrderByDecidedAtDesc(Long instrumentId);
}
