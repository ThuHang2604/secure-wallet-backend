package com.ewallet.service.impl;

import static com.ewallet.service.impl.TestWallets.wallet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.ewallet.dto.transaction.TransferRequest;
import com.ewallet.entity.Wallet;
import com.ewallet.service.Idempotency;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

/** Rules that live outside the services: on the wallet, the request and the request fingerprint. */
class MoneyRulesTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void aWalletOnlyMovesPositiveWholeAmounts() {
        Wallet wallet = wallet(1, 100);

        for (String amount : new String[] { "0", "-1", "0.5", "1.01" }) {
            assertThatThrownBy(() -> wallet.credit(new BigDecimal(amount))).as(amount)
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> wallet.debit(new BigDecimal(amount))).as(amount)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(wallet.getBalance()).isEqualByComparingTo("100");
    }

    @Test
    void transferAmountsAreDigitsOnly() {
        assertThat(violations("100")).isZero();
        for (String amount : new String[] { "0", "-1", "1.0", "1e3", "01", "" }) {
            assertThat(violations(amount)).as(amount).isPositive();
        }
    }

    @Test
    void theFingerprintDependsOnWhereEachPartEnds() {
        assertThat(Idempotency.hash("ab", "c")).isEqualTo(Idempotency.hash("ab", "c"))
                .isNotEqualTo(Idempotency.hash("a", "bc"));
    }

    private int violations(String amount) {
        return validator.validate(new TransferRequest(UUID.randomUUID().toString(), "bob", amount, null)).size();
    }
}
