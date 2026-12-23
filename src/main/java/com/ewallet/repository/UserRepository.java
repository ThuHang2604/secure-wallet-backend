package com.ewallet.repository;

import com.ewallet.dto.admin.AdminUserItem;
import com.ewallet.entity.Role;
import com.ewallet.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    // lower() on both sides, matching the unique index from V3
    @Query("select count(u) > 0 from User u where lower(u.username) = lower(:username)")
    boolean existsByUsernameIgnoringCase(@Param("username") String username);

    boolean existsByEmail(String email);

    boolean existsByRole(Role role);

    // The id only, so that lockById reads the row fresh rather than finding it already loaded
    @Query("select u.id from User u where u.email = :email")
    Optional<Long> findIdByEmail(@Param("email") String email);

    // Held while a session is started or the password changes, so the two cannot overlap
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(@Param("id") Long id);

    // locate rather than LIKE, so % and _ in the search text match only themselves. An empty query is
    // found at position 1 of every value, so it lists everyone. Left join: an account without a wallet
    // must still be visible to an admin
    @Query(value = "select new com.ewallet.dto.admin.AdminUserItem(u.id, u.username, u.email, u.displayName, "
            + "u.role, u.isActive, u.createdAt, w.publicId, w.status) "
            + "from User u left join Wallet w on w.user = u "
            + "where locate(lower(:query), lower(u.username)) > 0 or locate(lower(:query), lower(u.email)) > 0 "
            + "order by u.id desc",
            countQuery = "select count(u) from User u "
                    + "where locate(lower(:query), lower(u.username)) > 0 "
                    + "or locate(lower(:query), lower(u.email)) > 0")
    Page<AdminUserItem> searchForAdmin(@Param("query") String query, Pageable pageable);
}
