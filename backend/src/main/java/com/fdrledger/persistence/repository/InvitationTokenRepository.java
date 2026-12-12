package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.InvitationTokenEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface InvitationTokenRepository extends JpaRepository<InvitationTokenEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM InvitationTokenEntity t WHERE t.tokenHash = :tokenHash")
    Optional<InvitationTokenEntity> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);
}
