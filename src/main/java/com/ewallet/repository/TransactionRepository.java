package com.ewallet.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.Transaction;
import com.ewallet.entity.TransactionType;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    // Left joins: a top-up has no debit entry. UNIQUE (transaction_id, wallet_id, direction) and one debit
    // and one credit per transfer keep this to one row per transaction, so the count needs no distinct
    String ADMIN_LOOKUP = "from Transaction t "
            + "left join LedgerEntry debit on debit.transaction = t "
            + "and debit.direction = com.ewallet.entity.EntryDirection.DEBIT "
            + "left join debit.wallet senderWallet left join senderWallet.user sender "
            + "left join LedgerEntry credit on credit.transaction = t "
            + "and credit.direction = com.ewallet.entity.EntryDirection.CREDIT "
            + "left join credit.wallet recipientWallet left join recipientWallet.user recipient "
            + "where (:reference is null or t.reference = :reference) "
            + "and (:userId is null or sender.id = :userId or recipient.id = :userId) ";

    Optional<Transaction> findByInitiatorIdAndIdempotencyKey(Long initiatorId, String idempotencyKey);

    @Query("select coalesce(sum(t.amount), 0) from Transaction t where t.initiator.id = :userId "
            + "and t.type = :type and t.status = com.ewallet.entity.TransactionStatus.COMPLETED "
            + "and t.createdAt >= :since")
    BigDecimal sumCompletedSince(@Param("userId") Long userId, @Param("type") TransactionType type,
            @Param("since") Instant since);

    @Query(value = "select new com.ewallet.repository.AdminTransactionRow(t.publicId, t.reference, t.type, "
            + "t.status, t.amount, sender.id, sender.username, recipient.id, recipient.username, t.createdAt) "
            + ADMIN_LOOKUP + "order by t.id desc",
            countQuery = "select count(t) " + ADMIN_LOOKUP)
    Page<AdminTransactionRow> findForAdmin(@Param("reference") String reference, @Param("userId") Long userId,
            Pageable pageable);
}
