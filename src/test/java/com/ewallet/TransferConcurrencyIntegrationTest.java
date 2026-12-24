package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@Timeout(value = 2, unit = TimeUnit.MINUTES)
class TransferConcurrencyIntegrationTest extends MoneyTestSupport {

    @Test
    void concurrentTransfersCannotOverdrawAWallet() {
        TestUser sender = newUser();
        TestUser recipient = newUser();
        topUp(sender, newKey(), 1000);

        // Twice as many as the balance covers
        var responses = concurrently(20, i -> transfer(sender, recipient.username(), newKey(), 100));

        assertThat(responses).filteredOn(r -> r.getStatusCode() == HttpStatus.OK).hasSize(10);
        assertThat(responses).filteredOn(r -> r.getStatusCode() != HttpStatus.OK)
                .hasSize(10)
                .allSatisfy(r -> assertError(r, HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS"));
        assertThat(transferCount(sender)).isEqualTo(10);
        assertBalanceMatchesLedger(sender, 0);
        assertBalanceMatchesLedger(recipient, 1000);
    }

    @Test
    void concurrentTransfersCannotPassTheDailyMaximum() {
        TestUser sender = newUser();
        TestUser recipient = newUser();
        for (int i = 0; i < 5; i++) {
            topUp(sender, newKey(), 10_000_000);
        }
        // Enough for all six, so that only the daily limit of 50 million can refuse one
        TestUser friend = newUser();
        topUp(friend, newKey(), 10_000_000);
        transfer(friend, sender.username(), newKey(), 10_000_000);

        var responses = concurrently(6, i -> transfer(sender, recipient.username(), newKey(), 10_000_000));

        assertThat(responses).filteredOn(r -> r.getStatusCode() == HttpStatus.OK).hasSize(5);
        assertThat(responses).filteredOn(r -> r.getStatusCode() != HttpStatus.OK)
                .singleElement()
                .satisfies(r -> assertError(r, HttpStatus.UNPROCESSABLE_ENTITY, "DAILY_LIMIT_EXCEEDED"));
        assertBalanceMatchesLedger(sender, 10_000_000);
        assertBalanceMatchesLedger(recipient, 50_000_000);
    }

    @Test
    void oppositeTransfersDoNotDeadlock() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 10_000);
        topUp(bob, newKey(), 10_000);

        // Even requests go from Alice to Bob and odd ones back, all at once
        var responses = concurrently(40, i -> i % 2 == 0
                ? transfer(alice, bob.username(), newKey(), 100)
                : transfer(bob, alice.username(), newKey(), 30));

        // PostgreSQL would break a deadlock by failing one request with a 500
        assertThat(responses).allSatisfy(r -> assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
        assertBalanceMatchesLedger(alice, 10_000 - 20 * 100 + 20 * 30);
        assertBalanceMatchesLedger(bob, 10_000 + 20 * 100 - 20 * 30);
    }

    @Test
    void twoParallelRequestsWithOneKeyMakeOneTransfer() {
        TestUser sender = newUser();
        TestUser recipient = newUser();
        topUp(sender, newKey(), 1000);

        // Repeated, because two requests do not overlap every time
        for (int round = 1; round <= 10; round++) {
            String key = newKey();
            var responses = concurrently(2, i -> transfer(sender, recipient.username(), key, 10));

            assertThat(responses).allSatisfy(r -> assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
            assertThat(responses).extracting(ResponseEntity::getBody).containsOnly(responses.get(0).getBody());
            assertThat(transferCount(sender)).isEqualTo(round);
        }
        assertBalanceMatchesLedger(sender, 900);
        assertBalanceMatchesLedger(recipient, 100);
    }
}
