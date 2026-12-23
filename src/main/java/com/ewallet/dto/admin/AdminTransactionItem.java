package com.ewallet.dto.admin;

import java.time.Instant;
import java.util.UUID;

import com.ewallet.dto.Amounts;
import com.ewallet.entity.TransactionStatus;
import com.ewallet.entity.TransactionType;
import com.ewallet.repository.AdminTransactionRow;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A transaction as an admin sees it. The note is left out on purpose: it is a private message between the
 * two users, and an admin needs only who moved how much and when to answer a support question. No balances,
 * idempotency key, request hash or internal transaction and wallet ids either.
 */
@Schema(requiredProperties = { "id", "reference", "type", "status", "amount", "recipientId", "recipientUsername",
        "createdAt" })
public record AdminTransactionItem(
        @Schema(description = "Public identifier of the transaction") UUID id,
        @Schema(description = "Short code users quote to support", example = "TX9F2C41D07A6B3E58") String reference,
        TransactionType type,
        TransactionStatus status,
        @Schema(description = "Whole number of dong, never negative", pattern = "^[0-9]+$",
                example = "150000") String amount,
        @Schema(description = "The sending user's id, as in the user list; null for a top-up",
                types = { "integer", "null" }, format = "int64") Long senderId,
        @Schema(description = "null for a top-up", types = { "string", "null" }, example = "alice")
        String senderUsername,
        @Schema(description = "The receiving user's id, as in the user list; for a top-up, the wallet owner")
        Long recipientId,
        @Schema(example = "bob") String recipientUsername,
        Instant createdAt) {

    public static AdminTransactionItem from(AdminTransactionRow row) {
        return new AdminTransactionItem(row.transactionId(), row.reference(), row.type(), row.status(),
                Amounts.format(row.amount()), row.senderId(), row.senderUsername(), row.recipientId(),
                row.recipientUsername(), row.createdAt());
    }
}
