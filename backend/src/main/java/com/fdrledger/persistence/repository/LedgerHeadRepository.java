package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.LedgerHeadEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LedgerHeadRepository extends JpaRepository<LedgerHeadEntity, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM LedgerHeadEntity h WHERE h.id = :id")
    Optional<LedgerHeadEntity> findByIdForUpdate(@Param("id") Integer id);
}
