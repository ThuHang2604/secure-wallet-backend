package com.ewallet.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.transaction.TransactionResponse;
import com.ewallet.entity.Transaction;
import com.ewallet.entity.Wallet;
import com.ewallet.exception.ApiException;
import com.ewallet.repository.LedgerEntryRepository;
import com.ewallet.repository.TransactionRepository;

import lombok.RequiredArgsConstructor;

/** Makes a retried request return the first result instead of moving money again. */
@Component
@RequiredArgsConstructor
public class Idempotency {

    public static final String HEADER = "Idempotency-Key";

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{1,100}");

    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public void requireValidKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    HEADER + " header is required: 1-100 characters of A-Z a-z 0-9 . _ : -");
        }
    }

    /** A fingerprint of what was asked for. Lengths keep ("ab", "c") apart from ("a", "bc"). */
    public static String hash(String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String part : parts) {
                digest.update((part.length() + ":" + part).getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The earlier result if this user has used the key. Call it while holding the lock on the user's
     * wallet, so that two requests with one key cannot both find nothing.
     */
    public Optional<TransactionResponse> replay(Wallet wallet, String key, String requestHash) {
        return transactionRepository.findByInitiatorIdAndIdempotencyKey(wallet.getUser().getId(), key)
                .map(earlier -> {
                    requireSameRequest(earlier, requestHash);
                    return TransactionResponse.of(earlier, ledgerEntryRepository
                            .findFirstByTransactionIdAndWalletIdOrderById(earlier.getId(), wallet.getId())
                            .orElseThrow()
                            .getBalanceAfter());
                });
    }

    private void requireSameRequest(Transaction earlier, String requestHash) {
        if (!earlier.getRequestHash().equals(requestHash)) {
            throw new ApiException(ErrorCode.IDEMPOTENCY_CONFLICT,
                    "This " + HEADER + " was already used for a different request");
        }
    }
}
