package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.BootstrapStateEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface BootstrapStateRepository extends JpaRepository<BootstrapStateEntity, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM BootstrapStateEntity b WHERE b.id = :id")
    Optional<BootstrapStateEntity> findByIdForUpdate(@Param("id") Integer id);
}
