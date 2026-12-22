package com.ewallet.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.RefreshTokenFamily;

import jakarta.persistence.LockModeType;

public interface RefreshTokenFamilyRepository extends JpaRepository<RefreshTokenFamily, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from RefreshTokenFamily f where f.id = :id")
    Optional<RefreshTokenFamily> lockById(@Param("id") Long id);

    // Asked on every authenticated request; both columns have unique indexes
    boolean existsByPublicIdAndUserEmailAndRevokedAtIsNull(UUID publicId, String email);

    // Waits for a rotation in progress, which holds its family's row, and then revokes that family too
    @Modifying(flushAutomatically = true)
    @Query("update RefreshTokenFamily f set f.revokedAt = :now "
            + "where f.user.id = :userId and f.revokedAt is null and f.publicId <> :keep")
    void revokeAllExcept(@Param("userId") Long userId, @Param("keep") UUID keep, @Param("now") Instant now);
}
