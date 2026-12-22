package com.ewallet.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.ewallet.dto.ErrorCode;
import com.ewallet.exception.ApiException;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// No setters: balance and status must only change through methods that enforce the rules
@Entity
@Table(name = "wallets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Wallet {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true, updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 3)
    private CurrencyCode currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WalletStatus status;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    /** A new, empty, active VND wallet. */
    public static Wallet openFor(User user) {
        Wallet wallet = new Wallet();
        wallet.publicId = UUID.randomUUID();
        wallet.user = user;
        wallet.currency = CurrencyCode.VND;
        wallet.balance = BigDecimal.ZERO;
        wallet.status = WalletStatus.ACTIVE;
        return wallet;
    }

    /** Adds money. Call only on a wallet locked for update. */
    public void credit(BigDecimal amount) {
        requireMovable(amount);
        balance = balance.add(amount);
    }

    /** Takes money out. Call only on a wallet locked for update. */
    public void debit(BigDecimal amount) {
        requireMovable(amount);
        if (balance.compareTo(amount) < 0) {
            throw new ApiException(ErrorCode.INSUFFICIENT_FUNDS, "The balance is too low");
        }
        balance = balance.subtract(amount);
    }

    /** Stops money moving in or out. Call only on a wallet locked for update. */
    public void lock() {
        changeStatus(WalletStatus.LOCKED, "The wallet is already locked");
    }

    /** Lets money move again. Call only on a wallet locked for update. */
    public void unlock() {
        changeStatus(WalletStatus.ACTIVE, "The wallet is not locked");
    }

    // Refused rather than ignored, so the audit log never records a change that did not happen
    private void changeStatus(WalletStatus target, String alreadyThere) {
        if (status == target) {
            throw new ApiException(ErrorCode.STATE_UNCHANGED, alreadyThere);
        }
        status = target;
    }

    private void requireMovable(BigDecimal amount) {
        // Callers validate input first; reaching this with a bad amount is a bug
        if (amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Amount must be a positive whole number");
        }
        if (status != WalletStatus.ACTIVE) {
            throw new ApiException(ErrorCode.WALLET_LOCKED, "The wallet is locked");
        }
    }
}
