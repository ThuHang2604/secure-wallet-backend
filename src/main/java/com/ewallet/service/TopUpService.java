package com.ewallet.service;

import java.math.BigDecimal;
import java.util.UUID;

import com.ewallet.dto.transaction.TransactionResponse;

public interface TopUpService {

    TransactionResponse topUp(UUID walletId, String ownerEmail, String idempotencyKey, BigDecimal amount);
}
