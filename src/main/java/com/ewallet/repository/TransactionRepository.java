package com.ewallet.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.Transaction;
import com.ewallet.entity.TransactionType;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByInitiatorIdAndIdempotencyKey(Long initiatorId, String idempotencyKey);

    @Query("select coalesce(sum(t.amount), 0) from Transaction t where t.initiator.id = :userId "
            + "and t.type = :type and t.status = com.ewallet.entity.TransactionStatus.COMPLETED "
            + "and t.createdAt >= :since")
    BigDecimal sumCompletedSince(@Param("userId") Long userId, @Param("type") TransactionType type,
            @Param("since") Instant since);
}
