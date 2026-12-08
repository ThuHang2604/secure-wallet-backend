package com.ewallet.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.ewallet.entity.EntryDirection;
import com.ewallet.entity.TransactionStatus;
import com.ewallet.entity.TransactionType;

/** One ledger entry of a user's own wallet, with its transaction and who was on the other side. */
public record HistoryRow(UUID transactionId, String reference, TransactionType type, EntryDirection direction,
        BigDecimal amount, String counterpartyUsername, String note, TransactionStatus status, Instant createdAt,
        BigDecimal balanceAfter) {
}
