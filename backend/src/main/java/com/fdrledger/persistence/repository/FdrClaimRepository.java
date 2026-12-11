package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.FdrClaimEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FdrClaimRepository extends JpaRepository<FdrClaimEntity, Long> {
    Optional<FdrClaimEntity> findTopByInstrumentIdOrderByClaimVersionDesc(Long instrumentId);
    List<FdrClaimEntity> findByInstrumentIdOrderByClaimVersionDesc(Long instrumentId);

    @Query("SELECT COALESCE(MAX(c.claimVersion), 0) FROM FdrClaimEntity c WHERE c.instrumentId = :instrumentId")
    int findMaxClaimVersion(@Param("instrumentId") Long instrumentId);
}
