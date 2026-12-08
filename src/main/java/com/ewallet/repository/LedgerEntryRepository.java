package com.ewallet.repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.LedgerEntry;
import com.ewallet.entity.TransactionType;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    // Starts from the owner's own entries, so a transaction they are not part of cannot appear.
    // "other" is the opposite side of a transfer; a top-up has none
    String HISTORY = "select new com.ewallet.repository.HistoryRow(t.publicId, t.reference, t.type, e.direction, "
            + "e.amount, otherUser.username, t.note, t.status, t.createdAt, e.balanceAfter) "
            + "from LedgerEntry e join e.transaction t join e.wallet w join w.user owner "
            + "left join LedgerEntry other on other.transaction = t and other.wallet <> w "
            + "left join other.wallet otherWallet left join otherWallet.user otherUser "
            + "where owner.email = :email ";

    Optional<LedgerEntry> findFirstByTransactionIdAndWalletIdOrderById(Long transactionId, Long walletId);

    @Query(value = HISTORY + "and t.type in :types order by t.createdAt desc, e.id desc",
            countQuery = "select count(e) from LedgerEntry e "
                    + "where e.wallet.user.email = :email and e.transaction.type in :types")
    Page<HistoryRow> findHistory(@Param("email") String email, @Param("types") Collection<TransactionType> types,
            Pageable pageable);

    @Query(HISTORY + "and t.publicId = :transactionId")
    Optional<HistoryRow> findHistoryItem(@Param("email") String email, @Param("transactionId") UUID transactionId);
}
