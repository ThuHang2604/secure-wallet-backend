package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class TopUpIntegrationTest extends MoneyTestSupport {

    private static final long MAX = 10_000_000;

    @Test
    void creditsTheWalletWithOneLedgerEntry() {
        TestUser user = newUser();

        var response = topUp(user, newKey(), 150_000);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = response.getBody();
        assertThat(body.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("transactionId", "reference", "status", "amount", "balanceAfter");
        assertThat(body.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(body.get("amount").asText()).isEqualTo("150000");
        assertThat(body.get("balanceAfter").asText()).isEqualTo("150000");
        assertThat(entryCount(user)).isEqualTo(1);
        assertBalanceMatchesLedger(user, 150_000);
    }

    @Test
    void acceptsAJsonIntegerButNothingElse() {
        TestUser user = newUser();
        String path = "/api/wallets/" + user.walletId() + "/top-ups";

        assertThat(post(path, user.token(), newKey(), "{\"amount\":5000}").getStatusCode()).isEqualTo(HttpStatus.OK);
        for (String amount : new String[] { "1.5", "1.0", "1e3", "\"1.5\"", "\"1,000\"", "0", "-1", "\"\"",
                "\" 5\"", "true", "null", "123456789012345678" }) {
            var response = post(path, user.token(), newKey(), "{\"amount\":" + amount + "}");
            assertThat(response.getStatusCode()).as(amount).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody().get("code").asText()).as(amount).isEqualTo("VALIDATION_ERROR");
        }
        assertBalanceMatchesLedger(user, 5000);
    }

    @Test
    void needsAUsableIdempotencyKey() {
        TestUser user = newUser();

        for (String key : new String[] { null, "has space", "k".repeat(101) }) {
            assertError(topUp(user, key, 1000), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }
        assertBalanceMatchesLedger(user, 0);
    }

    @Test
    void anotherUsersWalletIsNotFound() {
        TestUser owner = newUser();
        TestUser other = newUser();

        for (String walletId : new String[] { owner.walletId(), UUID.randomUUID().toString() }) {
            assertError(post("/api/wallets/" + walletId + "/top-ups", other.token(), newKey(), "{\"amount\":1000}"),
                    HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        assertBalanceMatchesLedger(owner, 0);
    }

    @Test
    void aRetryReturnsTheFirstResultWithoutAddingAgain() {
        TestUser user = newUser();
        String key = newKey();
        JsonNode first = topUp(user, key, 1000).getBody();
        topUp(user, newKey(), 500);
        // Even though a new top-up would now be refused
        lockWallet(user);

        var retry = topUp(user, key, 1000);

        assertThat(retry.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(retry.getBody()).isEqualTo(first);
        assertBalanceMatchesLedger(user, 1500);
    }

    @Test
    void aKeyCannotBeReusedForAnotherAmountButBelongsToOneUser() {
        TestUser user = newUser();
        String key = newKey();
        topUp(user, key, 1000);

        assertError(topUp(user, key, 2000), HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
        assertThat(topUp(newUser(), key, 2000).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertBalanceMatchesLedger(user, 1000);
    }

    @Test
    void oneTopUpHasAMaximum() {
        TestUser user = newUser();

        assertError(topUp(user, newKey(), MAX + 1), HttpStatus.UNPROCESSABLE_ENTITY, "LIMIT_EXCEEDED");
        assertThat(topUp(user, newKey(), MAX).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertBalanceMatchesLedger(user, MAX);
    }

    @Test
    void theDailyTotalHasAMaximumThatResetsAtMidnightInVietnam() {
        TestUser user = newUser();
        for (int i = 0; i < 5; i++) {
            assertThat(topUp(user, newKey(), MAX).getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        assertError(topUp(user, newKey(), 1), HttpStatus.UNPROCESSABLE_ENTITY, "DAILY_LIMIT_EXCEEDED");

        // One second before today began in Vietnam
        jdbc.update("UPDATE transactions SET created_at = "
                + "date_trunc('day', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' "
                + "- interval '1 second' WHERE initiator_user_id = (SELECT id FROM users WHERE username = ?)",
                user.username());

        assertThat(topUp(user, newKey(), 1).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertBalanceMatchesLedger(user, 5 * MAX + 1);
    }

    @Test
    void aLockedWalletCannotBeToppedUp() {
        TestUser user = newUser();
        lockWallet(user);

        assertError(topUp(user, newKey(), 1000), HttpStatus.UNPROCESSABLE_ENTITY, "WALLET_LOCKED");
        assertBalanceMatchesLedger(user, 0);
    }

    @Test
    void concurrentTopUpsCannotPassTheDailyMaximum() {
        TestUser user = newUser();

        var responses = concurrently(10, i -> topUp(user, newKey(), MAX));

        assertThat(responses).filteredOn(r -> r.getStatusCode() == HttpStatus.OK).hasSize(5);
        assertThat(responses).filteredOn(r -> r.getStatusCode() == HttpStatus.UNPROCESSABLE_ENTITY).hasSize(5);
        assertBalanceMatchesLedger(user, 5 * MAX);
    }

    @Test
    void concurrentRetriesAddTheMoneyOnce() {
        TestUser user = newUser();
        String key = newKey();

        var responses = concurrently(10, i -> topUp(user, key, 1000));

        assertThat(responses).allMatch(r -> r.getStatusCode() == HttpStatus.OK);
        assertThat(responses).extracting(ResponseEntity::getBody).containsOnly(responses.get(0).getBody());
        assertThat(entryCount(user)).isEqualTo(1);
        assertBalanceMatchesLedger(user, 1000);
    }
}
