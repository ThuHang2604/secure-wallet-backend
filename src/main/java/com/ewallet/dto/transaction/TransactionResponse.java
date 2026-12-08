package com.ewallet.dto.transaction;

import java.math.BigDecimal;
import java.util.UUID;

import com.ewallet.dto.Amounts;
import com.ewallet.entity.Transaction;
import com.ewallet.entity.TransactionStatus;

import io.swagger.v3.oas.annotations.media.Schema;

/** The result for the caller. Nothing about anyone else's wallet belongs here. */
@Schema(requiredProperties = { "transactionId", "reference", "status", "amount", "balanceAfter" })
public record TransactionResponse(
        @Schema(description = "Public identifier of the transaction") UUID transactionId,
        @Schema(description = "Short code to quote to support", example = "TX9F2C41D07A6B3E58") String reference,
        TransactionStatus status,
        @Schema(description = "Whole number of dong", pattern = "^[0-9]+$", example = "150000") String amount,
        @Schema(description = "The caller's wallet balance right after this transaction",
                pattern = "^[0-9]+$", example = "400000") String balanceAfter) {

    public static TransactionResponse of(Transaction transaction, BigDecimal balanceAfter) {
        return new TransactionResponse(transaction.getPublicId(), transaction.getReference(), transaction.getStatus(),
                Amounts.format(transaction.getAmount()), Amounts.format(balanceAfter));
    }
}
