package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.FdrInstrumentEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FdrInstrumentRepository extends JpaRepository<FdrInstrumentEntity, Long> {
    Optional<FdrInstrumentEntity> findByInstitutionIdAndFdrRefNo(String institutionId, String fdrRefNo);
    List<FdrInstrumentEntity> findAllByOrderByIdDesc();
    List<FdrInstrumentEntity> findByInstitutionPkIdInOrderByIdDesc(Collection<Long> institutionPkIds);
    Optional<FdrInstrumentEntity> findByIdAndInstitutionPkIdIn(Long id, Collection<Long> institutionPkIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM FdrInstrumentEntity i WHERE i.id = :id")
    Optional<FdrInstrumentEntity> findByIdForUpdate(@Param("id") Long id);
}
