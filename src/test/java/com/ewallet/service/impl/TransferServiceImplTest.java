package com.ewallet.service.impl;

import static com.ewallet.service.impl.TestWallets.set;
import static com.ewallet.service.impl.TestWallets.wallet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import org.mockito.ArgumentCaptor;

import com.ewallet.config.MoneyLimits;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.transaction.TransactionResponse;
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

class TransferServiceImplTest {

    private static final long MAX = 500;
    private static final long DAILY_MAX = 800;
    // 17:30 UTC on 8 December is already 00:30 on 9 December in Vietnam
    private static final Instant NOW = Instant.parse("2026-12-08T17:30:00Z");

    private final WalletRepository wallets = mock(WalletRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final LedgerEntryRepository ledger = mock(LedgerEntryRepository.class);
    private final TransferServiceImpl service = new TransferServiceImpl(wallets, transactions, ledger,
            new Idempotency(transactions, ledger), new MoneyLimits(1, 1, MAX, DAILY_MAX, ZoneId.of("Asia/Ho_Chi_Minh")),
            Clock.fixed(NOW, ZoneOffset.UTC), mock(AuditLog.class));

    private final UUID fromPublicId = UUID.randomUUID();
    // The sender has the higher id, so that locking in id order differs from sender first
    private final Wallet from = wallet(2, 1000);
    private final Wallet to = wallet(1, 50);

    @BeforeEach
    void twoWallets() {
        when(wallets.findIdByPublicIdAndUserEmail(fromPublicId, "sender@example.com")).thenReturn(Optional.of(2L));
        when(wallets.findIdOfActiveUser("bob")).thenReturn(Optional.of(1L));
        when(wallets.lockById(2L)).thenReturn(Optional.of(from));
        when(wallets.lockById(1L)).thenReturn(Optional.of(to));
        when(transactions.save(any())).thenAnswer(call -> call.getArgument(0));
        sentToday(0);
    }

    @Test
    void movesTheMoneyAndRecordsADebitAndACredit() {
        TransactionResponse response = send("bob", 400);

        assertThat(from.getBalance()).isEqualByComparingTo("600");
        assertThat(to.getBalance()).isEqualByComparingTo("450");
        assertThat(response.balanceAfter()).isEqualTo("600");
        ArgumentCaptor<LedgerEntry> entries = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledger, times(2)).save(entries.capture());
        assertThat(entries.getAllValues())
                .extracting(LedgerEntry::getWallet, LedgerEntry::getDirection, e -> e.getBalanceAfter().intValue())
                .containsExactly(org.assertj.core.groups.Tuple.tuple(from, EntryDirection.DEBIT, 600),
                        org.assertj.core.groups.Tuple.tuple(to, EntryDirection.CREDIT, 450));
    }

    @Test
    void locksTheLowerIdFirst() {
        send("bob", 1);

        var order = inOrder(wallets);
        order.verify(wallets).lockById(1L);
        order.verify(wallets).lockById(2L);
    }

    @Test
    void theSourceWalletMustBeTheCallers() {
        assertThatThrownBy(() -> service.transfer("someone-else@example.com", "key", fromPublicId, "bob",
                BigDecimal.ONE, null)).isInstanceOf(NotFoundException.class);
        verify(wallets, never()).lockById(any());
    }

    @Test
    void theRecipientMustExist() {
        assertRefused(ErrorCode.RECIPIENT_NOT_FOUND, "nobody", 1);
    }

    @Test
    void theRecipientCannotBeTheSender() {
        when(wallets.findIdOfActiveUser("me")).thenReturn(Optional.of(2L));

        assertRefused(ErrorCode.SAME_WALLET, "me", 1);
    }

    @Test
    void aLockedSenderCannotSend() {
        set(from, "status", WalletStatus.LOCKED);

        assertRefused(ErrorCode.WALLET_LOCKED, "bob", 1);
    }

    @Test
    void aLockedRecipientCannotReceive() {
        set(to, "status", WalletStatus.LOCKED);

        assertRefused(ErrorCode.WALLET_LOCKED, "bob", 1);
    }

    @Test
    void bothWalletsMustUseTheSameCurrency() {
        // VND is the only currency so far, so a missing one stands in for a different one
        set(to, "currency", null);

        assertRefused(ErrorCode.CURRENCY_MISMATCH, "bob", 1);
    }

    @Test
    void oneTransferHasAMaximum() {
        assertRefused(ErrorCode.LIMIT_EXCEEDED, "bob", MAX + 1);

        send("bob", MAX);
        assertThat(from.getBalance()).isEqualByComparingTo("500");
    }

    @Test
    void theDaysTotalHasAMaximum() {
        sentToday(DAILY_MAX - 100);

        assertRefused(ErrorCode.DAILY_LIMIT_EXCEEDED, "bob", 101);

        send("bob", 100);
        assertThat(from.getBalance()).isEqualByComparingTo("900");
    }

    @Test
    void theDayStartsAtMidnightInVietnam() {
        send("bob", 1);

        verify(transactions).sumCompletedSince(from.getUser().getId(), TransactionType.TRANSFER,
                Instant.parse("2026-12-08T17:00:00Z"));
    }

    @Test
    void theBalanceMustCoverTheAmountExactlyOrMore() {
        set(from, "balance", BigDecimal.valueOf(100));

        assertRefused(ErrorCode.INSUFFICIENT_FUNDS, "bob", 101);

        send("bob", 100);
        assertThat(from.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void anUnusableKeyIsRefusedBeforeAnythingIsRead() {
        assertThatThrownBy(() -> service.transfer("sender@example.com", null, fromPublicId, "bob", BigDecimal.ONE,
                null)).isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(wallets, never()).findIdByPublicIdAndUserEmail(any(), any());
    }

    private void sentToday(long total) {
        when(transactions.sumCompletedSince(any(), eq(TransactionType.TRANSFER), any()))
                .thenReturn(BigDecimal.valueOf(total));
    }

    private TransactionResponse send(String toUsername, long amount) {
        return service.transfer("sender@example.com", "key", fromPublicId, toUsername, BigDecimal.valueOf(amount),
                null);
    }

    private void assertRefused(ErrorCode code, String toUsername, long amount) {
        BigDecimal fromBefore = from.getBalance();
        BigDecimal toBefore = to.getBalance();

        assertThatThrownBy(() -> send(toUsername, amount))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo(code));

        assertThat(from.getBalance()).isEqualByComparingTo(fromBefore);
        assertThat(to.getBalance()).isEqualByComparingTo(toBefore);
        verify(transactions, never()).save(any(Transaction.class));
        verify(ledger, never()).save(any(LedgerEntry.class));
    }
}
