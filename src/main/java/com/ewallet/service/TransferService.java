package com.ewallet.service;

import java.math.BigDecimal;
import java.util.UUID;

import com.ewallet.dto.transaction.TransactionResponse;

public interface TransferService {

    TransactionResponse transfer(String senderEmail, String idempotencyKey, UUID fromWalletId, String toUsername,
            BigDecimal amount, String note);
}
