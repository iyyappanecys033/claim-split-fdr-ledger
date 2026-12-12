package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.SecurityEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SecurityEventRepository extends JpaRepository<SecurityEventEntity, Long> {
    List<SecurityEventEntity> findByEventTypeOrderByCreatedAtDesc(String eventType);
}
