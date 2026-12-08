package com.ewallet.service.impl;

import java.math.BigDecimal;

import org.springframework.test.util.ReflectionTestUtils;

import com.ewallet.entity.User;
import com.ewallet.entity.Wallet;

/** Wallets as if they had been loaded from the database. */
final class TestWallets {

    private TestWallets() {
    }

    static Wallet wallet(long id, long balance) {
        User user = User.builder().id(id * 100).build();
        Wallet wallet = Wallet.openFor(user);
        ReflectionTestUtils.setField(wallet, "id", id);
        ReflectionTestUtils.setField(wallet, "balance", BigDecimal.valueOf(balance));
        return wallet;
    }

    static void set(Wallet wallet, String field, Object value) {
        ReflectionTestUtils.setField(wallet, field, value);
    }
}
