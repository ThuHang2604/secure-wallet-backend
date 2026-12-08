package com.ewallet.dto.transaction;

import java.time.Instant;
import java.util.UUID;

import com.ewallet.dto.Amounts;
import com.ewallet.entity.EntryDirection;
import com.ewallet.entity.TransactionStatus;
import com.ewallet.entity.TransactionType;
import com.ewallet.repository.HistoryRow;

import io.swagger.v3.oas.annotations.media.Schema;

/** A transaction as the caller sees it. The only thing shown about the other side is the username. */
@Schema(requiredProperties = { "id", "reference", "type", "direction", "amount", "status", "createdAt",
        "balanceAfter" })
public record TransactionItem(
        @Schema(description = "Public identifier of the transaction") UUID id,
        @Schema(description = "Short code to quote to support", example = "TX9F2C41D07A6B3E58") String reference,
        TransactionType type,
        @Schema(description = "IN for money received or topped up, OUT for money sent") Direction direction,
        @Schema(description = "Whole number of dong, never negative", pattern = "^[0-9]+$",
                example = "150000") String amount,
        @Schema(description = "The other user in a transfer; null for a top-up", types = { "string", "null" },
                example = "alice") String counterpartyUsername,
        @Schema(description = "The sender's message; null if there is none", types = { "string", "null" },
                example = "Lunch") String note,
        TransactionStatus status,
        Instant createdAt,
        @Schema(description = "The caller's wallet balance right after this transaction",
                pattern = "^[0-9]+$", example = "400000") String balanceAfter) {

    public static TransactionItem from(HistoryRow row) {
        return new TransactionItem(row.transactionId(), row.reference(), row.type(),
                row.direction() == EntryDirection.CREDIT ? Direction.IN : Direction.OUT,
                Amounts.format(row.amount()), row.counterpartyUsername(), row.note(), row.status(), row.createdAt(),
                Amounts.format(row.balanceAfter()));
    }
}
