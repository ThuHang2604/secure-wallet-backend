package com.ewallet.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.RefreshToken;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    // The id only: loading the token before its family is locked would keep a stale copy
    @Query("select t.family.id from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<Long> findFamilyId(@Param("tokenHash") String tokenHash);

    Optional<RefreshToken> findByTokenHash(String tokenHash);
}
