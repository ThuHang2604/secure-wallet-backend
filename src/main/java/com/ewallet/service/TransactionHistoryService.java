package com.ewallet.service;

import java.util.UUID;

import com.ewallet.dto.transaction.TransactionItem;
import com.ewallet.dto.transaction.TransactionPage;
import com.ewallet.entity.TransactionType;

public interface TransactionHistoryService {

    int MAX_PAGE_SIZE = 50;

    /** @param type only this type, or every type if null */
    TransactionPage list(String ownerEmail, TransactionType type, int page, int size);

    TransactionItem get(String ownerEmail, UUID transactionId);
}
