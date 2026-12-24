package com.ewallet.service.impl;

import static com.ewallet.service.impl.TestWallets.set;
import static com.ewallet.service.impl.TestWallets.wallet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ewallet.config.MoneyLimits;
import com.ewallet.dto.ErrorCode;
import com.ewallet.entity.LedgerEntry;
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

class TopUpServiceImplTest {

    // 17:30 UTC on 8 December is already 00:30 on 9 December in Vietnam
    private static final Instant NOW = Instant.parse("2026-12-08T17:30:00Z");

    private final WalletRepository wallets = mock(WalletRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final LedgerEntryRepository ledger = mock(LedgerEntryRepository.class);
    private final TopUpServiceImpl service = new TopUpServiceImpl(wallets, transactions, ledger,
            new Idempotency(transactions, ledger),
            new MoneyLimits(100, 250, 1, 1, ZoneId.of("Asia/Ho_Chi_Minh")), Clock.fixed(NOW, ZoneOffset.UTC), mock(AuditLog.class));

    private final UUID publicId = UUID.randomUUID();
    private final Wallet wallet = wallet(1, 0);

    @BeforeEach
    void oneWallet() {
        when(wallets.lockByPublicIdAndUserEmail(publicId, "owner@example.com")).thenReturn(Optional.of(wallet));
        when(transactions.save(any())).thenAnswer(call -> call.getArgument(0));
        toppedUpToday(0);
    }

    @Test
    void theWalletMustBeTheCallers() {
        assertThatThrownBy(() -> service.topUp(publicId, "someone-else@example.com", "key", BigDecimal.ONE))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void oneTopUpHasAMaximum() {
        assertRefused(ErrorCode.LIMIT_EXCEEDED, 101);

        topUp(100);
        assertThat(wallet.getBalance()).isEqualByComparingTo("100");
    }

    @Test
    void theDaysTotalHasAMaximum() {
        toppedUpToday(200);

        assertRefused(ErrorCode.DAILY_LIMIT_EXCEEDED, 51);

        topUp(50);
        assertThat(wallet.getBalance()).isEqualByComparingTo("50");
    }

    @Test
    void theDayStartsAtMidnightInVietnam() {
        topUp(1);

        verify(transactions).sumCompletedSince(wallet.getUser().getId(), TransactionType.TOP_UP,
                Instant.parse("2026-12-08T17:00:00Z"));
    }

    @Test
    void aLockedWalletCannotBeToppedUp() {
        set(wallet, "status", WalletStatus.LOCKED);

        assertRefused(ErrorCode.WALLET_LOCKED, 1);
    }

    private void toppedUpToday(long total) {
        when(transactions.sumCompletedSince(any(), eq(TransactionType.TOP_UP), any()))
                .thenReturn(BigDecimal.valueOf(total));
    }

    private void topUp(long amount) {
        service.topUp(publicId, "owner@example.com", "key", BigDecimal.valueOf(amount));
    }

    private void assertRefused(ErrorCode code, long amount) {
        assertThatThrownBy(() -> topUp(amount))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo(code));
        assertThat(wallet.getBalance()).isEqualByComparingTo("0");
        verify(ledger, never()).save(any(LedgerEntry.class));
    }
}
