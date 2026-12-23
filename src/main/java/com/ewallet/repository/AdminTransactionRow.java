package com.ewallet.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.ewallet.entity.TransactionStatus;
import com.ewallet.entity.TransactionType;

/** One transaction with the users on both sides. The sender is null for a top-up. */
public record AdminTransactionRow(UUID transactionId, String reference, TransactionType type,
        TransactionStatus status, BigDecimal amount, Long senderId, String senderUsername, Long recipientId,
        String recipientUsername, Instant createdAt) {
}
