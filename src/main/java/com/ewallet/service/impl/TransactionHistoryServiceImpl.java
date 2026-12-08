package com.ewallet.service.impl;

import java.util.EnumSet;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.transaction.TransactionItem;
import com.ewallet.dto.transaction.TransactionPage;
import com.ewallet.entity.TransactionType;
import com.ewallet.exception.ApiException;
import com.ewallet.exception.NotFoundException;
import com.ewallet.repository.LedgerEntryRepository;
import com.ewallet.service.TransactionHistoryService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TransactionHistoryServiceImpl implements TransactionHistoryService {
    private final LedgerEntryRepository ledgerEntryRepository;

    @Override
    public TransactionPage list(String ownerEmail, TransactionType type, int page, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        // The upper bound keeps page * size within what a query offset can hold
        if (page < 0 || page > Integer.MAX_VALUE / MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "page is out of range");
        }
        Page<TransactionItem> result = ledgerEntryRepository
                .findHistory(ownerEmail, type == null ? EnumSet.allOf(TransactionType.class) : EnumSet.of(type),
                        PageRequest.of(page, size))
                .map(TransactionItem::from);
        return new TransactionPage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public TransactionItem get(String ownerEmail, UUID transactionId) {
        // Someone else's transaction is the same as a missing one
        return ledgerEntryRepository.findHistoryItem(ownerEmail, transactionId)
                .map(TransactionItem::from)
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
    }
}
