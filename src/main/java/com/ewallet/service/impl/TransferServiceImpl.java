package com.ewallet.service.impl;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
import com.ewallet.entity.WalletStatus;
import com.ewallet.exception.ApiException;
import com.ewallet.exception.NotFoundException;
import com.ewallet.repository.LedgerEntryRepository;
import com.ewallet.repository.TransactionRepository;
import com.ewallet.repository.WalletRepository;
import com.ewallet.service.AuditLog;
import com.ewallet.service.Idempotency;
import com.ewallet.service.TransferService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TransferServiceImpl implements TransferService {
    private final WalletRepository walletRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final Idempotency idempotency;
    private final MoneyLimits limits;
    private final Clock clock;
    private final AuditLog auditLog;

    @Override
    @Transactional
    public TransactionResponse transfer(String senderEmail, String idempotencyKey, UUID fromWalletId,
            String toUsername, BigDecimal amount, String note) {
        idempotency.requireValidKey(idempotencyKey);
        // Ids only: a wallet loaded before it is locked could hold a stale balance
        Long fromId = walletRepository.findIdByPublicIdAndUserEmail(fromWalletId, senderEmail)
                .orElseThrow(() -> new NotFoundException("Wallet not found"));
        Long toId = walletRepository.findIdOfActiveUser(toUsername).orElse(null);

        // Always the lower id first, so that A to B and B to A cannot deadlock
        Map<Long, Wallet> locked = Stream.of(fromId, toId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .map(id -> walletRepository.lockById(id).orElseThrow())
                .collect(Collectors.toMap(Wallet::getId, Function.identity()));
        Wallet from = locked.get(fromId);

        String requestHash = Idempotency.hash(TransactionType.TRANSFER.name(), fromWalletId.toString(),
                toUsername.toLowerCase(Locale.ROOT), amount.toPlainString(), Objects.requireNonNullElse(note, ""));
        // Before the rules: a retry gets the first result even if it would be refused today
        var earlier = idempotency.replay(from, idempotencyKey, requestHash);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        if (toId == null) {
            throw new ApiException(ErrorCode.RECIPIENT_NOT_FOUND, "No user can receive money under that username");
        }
        Wallet to = locked.get(toId);
        requireAllowed(from, to, amount);

        from.debit(amount);
        to.credit(amount);

        Transaction transaction = transactionRepository.save(Transaction.completed(TransactionType.TRANSFER, amount,
                from.getCurrency(), from.getUser(), idempotencyKey, requestHash, note));
        ledgerEntryRepository.save(LedgerEntry.record(transaction, from, EntryDirection.DEBIT));
        ledgerEntryRepository.save(LedgerEntry.record(transaction, to, EntryDirection.CREDIT));
        auditLog.success(AuditAction.TRANSFER, from.getUser().getId(), transaction.getReference());
        return TransactionResponse.of(transaction, from.getBalance());
    }

    // Sender's balance and lock status are checked by Wallet itself
    private void requireAllowed(Wallet from, Wallet to, BigDecimal amount) {
        if (from.getId().equals(to.getId())) {
            throw new ApiException(ErrorCode.SAME_WALLET, "You cannot send money to yourself");
        }
        if (amount.compareTo(BigDecimal.valueOf(limits.transferMax())) > 0) {
            throw new ApiException(ErrorCode.LIMIT_EXCEEDED,
                    "A transfer can be at most " + limits.transferMax() + " VND");
        }
        // The sender's wallet is locked, so concurrent transfers cannot both fit under the daily limit
        BigDecimal today = transactionRepository.sumCompletedSince(from.getUser().getId(), TransactionType.TRANSFER,
                limits.startOfDay(clock.instant()));
        if (today.add(amount).compareTo(BigDecimal.valueOf(limits.transferDailyMax())) > 0) {
            throw new ApiException(ErrorCode.DAILY_LIMIT_EXCEEDED,
                    "Transfers can total at most " + limits.transferDailyMax() + " VND per day");
        }
        if (from.getCurrency() != to.getCurrency()) {
            throw new ApiException(ErrorCode.CURRENCY_MISMATCH, "The wallets use different currencies");
        }
        if (to.getStatus() != WalletStatus.ACTIVE) {
            throw new ApiException(ErrorCode.WALLET_LOCKED, "The recipient's wallet cannot receive money");
        }
    }
}
