package com.ewallet.service.impl;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ewallet.config.MoneyLimits;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.transaction.TransactionResponse;
import com.ewallet.entity.AuditAction;
import com.ewallet.entity.EntryDirection;
import com.ewallet.entity.LedgerEntry;
import com.ewallet.entity.Transaction;
import com.ewallet.entity.TransactionType;
import com.ewallet.entity.Wallet;
import com.ewallet.exception.ApiException;
import com.ewallet.exception.NotFoundException;
import com.ewallet.repository.LedgerEntryRepository;
import com.ewallet.repository.TransactionRepository;
import com.ewallet.repository.WalletRepository;
import com.ewallet.service.AuditLog;
import com.ewallet.service.Idempotency;
import com.ewallet.service.TopUpService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TopUpServiceImpl implements TopUpService {
    private final WalletRepository walletRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final Idempotency idempotency;
    private final MoneyLimits limits;
    private final Clock clock;
    private final AuditLog auditLog;

    @Override
    @Transactional
    public TransactionResponse topUp(UUID walletId, String ownerEmail, String idempotencyKey, BigDecimal amount) {
        idempotency.requireValidKey(idempotencyKey);
        // Locked before anything is read, so concurrent requests cannot both fit under the daily limit
        Wallet wallet = walletRepository.lockByPublicIdAndUserEmail(walletId, ownerEmail)
                .orElseThrow(() -> new NotFoundException("Wallet not found"));

        String requestHash = Idempotency.hash(TransactionType.TOP_UP.name(), walletId.toString(),
                amount.toPlainString());
        // Before the rules: a retry gets the first result even if it would be refused today
        var earlier = idempotency.replay(wallet, idempotencyKey, requestHash);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        requireWithinLimits(wallet, amount);
        wallet.credit(amount);

        Transaction transaction = transactionRepository.save(Transaction.completed(TransactionType.TOP_UP, amount,
                wallet.getCurrency(), wallet.getUser(), idempotencyKey, requestHash, null));
        ledgerEntryRepository.save(LedgerEntry.record(transaction, wallet, EntryDirection.CREDIT));
        auditLog.success(AuditAction.TOP_UP, wallet.getUser().getId(), transaction.getReference());
        return TransactionResponse.of(transaction, wallet.getBalance());
    }

    private void requireWithinLimits(Wallet wallet, BigDecimal amount) {
        if (amount.compareTo(BigDecimal.valueOf(limits.topUpMax())) > 0) {
            throw new ApiException(ErrorCode.LIMIT_EXCEEDED,
                    "A top-up can be at most " + limits.topUpMax() + " VND");
        }
        Instant startOfDay = LocalDate.ofInstant(clock.instant(), limits.dayZone())
                .atStartOfDay(limits.dayZone())
                .toInstant();
        BigDecimal today = transactionRepository.sumCompletedSince(wallet.getUser().getId(), TransactionType.TOP_UP,
                startOfDay);
        if (today.add(amount).compareTo(BigDecimal.valueOf(limits.topUpDailyMax())) > 0) {
            throw new ApiException(ErrorCode.DAILY_LIMIT_EXCEEDED,
                    "Top-ups can total at most " + limits.topUpDailyMax() + " VND per day");
        }
    }
}
