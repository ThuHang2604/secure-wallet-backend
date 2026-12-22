package com.ewallet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.Wallet;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    List<Wallet> findByUserEmail(String email);

    Optional<Wallet> findByPublicIdAndUserEmail(UUID publicId, String email);

    // Native because Hibernate's pessimistic lock is FOR NO KEY UPDATE on PostgreSQL
    @Query(value = "SELECT w.* FROM wallets w JOIN users u ON u.id = w.user_id "
            + "WHERE w.public_id = :publicId AND u.email = :email FOR UPDATE OF w", nativeQuery = true)
    Optional<Wallet> lockByPublicIdAndUserEmail(@Param("publicId") UUID publicId, @Param("email") String email);

    @Query(value = "SELECT * FROM wallets WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Wallet> lockById(@Param("id") Long id);

    // The id only, so that lockById reads the row fresh rather than finding it already loaded
    @Query("select w.id from Wallet w where w.publicId = :publicId")
    Optional<Long> findIdByPublicId(@Param("publicId") UUID publicId);

    @Query("select w.id from Wallet w where w.publicId = :publicId and w.user.email = :email")
    Optional<Long> findIdByPublicIdAndUserEmail(@Param("publicId") UUID publicId, @Param("email") String email);

    // A disabled account cannot receive money. lower() matches the unique index on usernames
    @Query("select w.id from Wallet w where lower(w.user.username) = lower(:username) and w.user.isActive = true")
    Optional<Long> findIdOfActiveUser(@Param("username") String username);
}
