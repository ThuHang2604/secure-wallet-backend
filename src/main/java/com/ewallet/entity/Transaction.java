package com.ewallet.entity;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "transactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Transaction {
    private static final SecureRandom RANDOM = new SecureRandom();

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @Column(nullable = false, unique = true, updatable = false, length = 32)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 3)
    private CurrencyCode currency;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "initiator_user_id", nullable = false, updatable = false)
    private User initiator;

    @Column(nullable = false, updatable = false, length = 100)
    private String idempotencyKey;

    @Column(nullable = false, updatable = false, length = 64)
    private String requestHash;

    @Column(updatable = false, length = 200)
    private String note;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** A movement applied in the same database transaction that records it. */
    public static Transaction completed(TransactionType type, BigDecimal amount, CurrencyCode currency,
            User initiator, String idempotencyKey, String requestHash, String note) {
        Transaction transaction = new Transaction();
        transaction.publicId = UUID.randomUUID();
        transaction.reference = newReference();
        transaction.type = type;
        transaction.status = TransactionStatus.COMPLETED;
        transaction.amount = amount;
        transaction.currency = currency;
        transaction.initiator = initiator;
        transaction.idempotencyKey = idempotencyKey;
        transaction.requestHash = requestHash;
        transaction.note = note;
        return transaction;
    }

    // Short enough to read out to support, and random so it says nothing about other transactions
    private static String newReference() {
        byte[] bytes = new byte[8];
        RANDOM.nextBytes(bytes);
        return "TX" + HexFormat.of().withUpperCase().formatHex(bytes);
    }
}
