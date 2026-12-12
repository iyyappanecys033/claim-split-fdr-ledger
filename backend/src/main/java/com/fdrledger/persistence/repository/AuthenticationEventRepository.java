package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.AuthenticationEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuthenticationEventRepository extends JpaRepository<AuthenticationEventEntity, Long> {
    List<AuthenticationEventEntity> findByUserIdOrderByCreatedAtDesc(Long userId);
}
