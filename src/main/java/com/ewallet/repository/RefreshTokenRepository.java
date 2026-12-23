package com.ewallet.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.RefreshToken;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    // The id only: loading the token before its family is locked would keep a stale copy
    @Query("select t.family.id from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<Long> findFamilyId(@Param("tokenHash") String tokenHash);

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    // Leaves earlier times of use alone, or each retry would extend the time for the next one
    @Modifying(flushAutomatically = true)
    @Query("update RefreshToken t set t.usedAt = :now where t.family.id = :familyId and t.usedAt is null")
    void markUnusedAsUsed(@Param("familyId") Long familyId, @Param("now") Instant now);
}
