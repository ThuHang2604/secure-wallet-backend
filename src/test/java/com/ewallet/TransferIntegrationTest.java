package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class TransferIntegrationTest extends MoneyTestSupport {

    private static final long MAX = 20_000_000;
    private static final long DAILY_MAX = 10_000_000;

    @Test
    void movesMoneyAndTellsTheSenderOnlyAboutTheirOwnWallet() {
        TestUser sender = funded(1000);
        TestUser recipient = newUser();

        // Usernames match in any case
        var response = transfer(sender, recipient.username().toUpperCase(Locale.ROOT), newKey(), 400);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = response.getBody();
        assertThat(body.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("transactionId", "reference", "status", "amount", "balanceAfter");
        assertThat(body.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(body.get("amount").asText()).isEqualTo("400");
        assertThat(body.get("balanceAfter").asText()).isEqualTo("600");
        assertBalanceMatchesLedger(sender, 600);
        assertBalanceMatchesLedger(recipient, 400);
    }

    @Test
    void insufficientFundsChangeNothingAndLeaveTheKeyUsable() {
        TestUser sender = funded(100);
        TestUser recipient = newUser();
        String key = newKey();

        assertError(transfer(sender, recipient.username(), key, 101),
                HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS");
        assertThat(transferCount(sender)).isZero();
        assertBalanceMatchesLedger(sender, 100);
        assertBalanceMatchesLedger(recipient, 0);

        topUp(sender, newKey(), 1);
        assertThat(transfer(sender, recipient.username(), key, 101).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertBalanceMatchesLedger(sender, 0);
    }

    @Test
    void aLockedWalletCanNeitherSendNorReceive() {
        TestUser active = funded(100);
        TestUser locked = funded(100);
        lockWallet(locked);

        assertError(transfer(locked, active.username(), newKey(), 10),
                HttpStatus.UNPROCESSABLE_ENTITY, "WALLET_LOCKED");
        assertError(transfer(active, locked.username(), newKey(), 10),
                HttpStatus.UNPROCESSABLE_ENTITY, "WALLET_LOCKED");
        assertBalanceMatchesLedger(active, 100);
        assertBalanceMatchesLedger(locked, 100);
    }

    @Test
    void moneyCannotBeSentToOneself() {
        TestUser user = funded(100);

        assertError(transfer(user, user.username().toUpperCase(Locale.ROOT), newKey(), 10),
                HttpStatus.UNPROCESSABLE_ENTITY, "SAME_WALLET");
        assertBalanceMatchesLedger(user, 100);
        assertThat(entryCount(user)).isEqualTo(1);
    }

    @Test
    void unknownAndDisabledRecipientsLookTheSame() {
        TestUser sender = funded(100);
        TestUser disabled = newUser();
        jdbc.update("UPDATE users SET is_active = false WHERE username = ?", disabled.username());

        for (String username : new String[] { "nobody-by-this-name", disabled.username() }) {
            var response = transfer(sender, username, newKey(), 10);
            assertError(response, HttpStatus.UNPROCESSABLE_ENTITY, "RECIPIENT_NOT_FOUND");
            assertThat(response.getBody().get("message").asText())
                    .isEqualTo("No user can receive money under that username");
        }
        assertBalanceMatchesLedger(sender, 100);
        assertBalanceMatchesLedger(disabled, 0);
    }

    @Test
    void anotherUsersWalletCannotBeTheSource() {
        TestUser victim = funded(100);
        TestUser attacker = newUser();

        for (String walletId : new String[] { victim.walletId(), UUID.randomUUID().toString() }) {
            assertError(post("/api/transfers", attacker.token(), newKey(),
                    body(walletId, attacker.username(), "10", null)), HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        assertBalanceMatchesLedger(victim, 100);
        assertBalanceMatchesLedger(attacker, 0);
    }

    @Test
    void oneTransferHasAMaximum() {
        TestUser sender = newUser();
        TestUser recipient = newUser();
        for (int i = 0; i < 3; i++) {
            topUp(sender, newKey(), 10_000_000);
        }

        assertError(transfer(sender, recipient.username(), newKey(), MAX + 1),
                HttpStatus.UNPROCESSABLE_ENTITY, "LIMIT_EXCEEDED");
        // Allowed for one transfer, but the daily limit is lower
        assertError(transfer(sender, recipient.username(), newKey(), MAX),
                HttpStatus.UNPROCESSABLE_ENTITY, "DAILY_LIMIT_EXCEEDED");
        assertBalanceMatchesLedger(recipient, 0);
    }

    @Test
    void theDailyTotalHasAMaximumThatResetsAtMidnightInVietnam() {
        TestUser sender = newUser();
        TestUser recipient = newUser();
        topUp(sender, newKey(), DAILY_MAX);
        // Received money can be sent too, so the balance may be above the daily limit
        assertThat(transfer(funded(1), sender.username(), newKey(), 1).getStatusCode()).isEqualTo(HttpStatus.OK);
        for (long amount : new long[] { 6_000_000, DAILY_MAX - 6_000_000 }) {
            assertThat(transfer(sender, recipient.username(), newKey(), amount).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
        }
        assertError(transfer(sender, recipient.username(), newKey(), 1), HttpStatus.UNPROCESSABLE_ENTITY,
                "DAILY_LIMIT_EXCEEDED");
        assertBalanceMatchesLedger(sender, 1);

        // One second before today began in Vietnam
        jdbc.update("UPDATE transactions SET created_at = "
                + "date_trunc('day', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' "
                + "- interval '1 second' WHERE initiator_user_id = (SELECT id FROM users WHERE username = ?)",
                sender.username());

        assertThat(transfer(sender, recipient.username(), newKey(), 1).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertBalanceMatchesLedger(recipient, DAILY_MAX + 1);
    }

    @Test
    void invalidRequestsAreRefused() {
        TestUser sender = funded(100);
        String to = newUser().username();

        for (String json : new String[] {
                body(sender.walletId(), to, "0", null),
                body(sender.walletId(), to, "1.5", null),
                body("not-a-wallet-id", to, "10", null),
                body(sender.walletId(), "", "10", null),
                body(sender.walletId(), "nul\\u0000name", "10", null),
                body(sender.walletId(), to, "10", "nul\\u0000note"),
                body(sender.walletId(), to, "10", "n".repeat(201)),
                "{}" }) {
            var response = post("/api/transfers", sender.token(), newKey(), json);
            assertThat(response.getStatusCode()).as(json).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody().get("code").asText()).as(json).isEqualTo("VALIDATION_ERROR");
        }
        assertError(post("/api/transfers", sender.token(), null, body(sender.walletId(), to, "10", null)),
                HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        assertBalanceMatchesLedger(sender, 100);
    }

    @Test
    void theNoteIsStoredTrimmed() {
        TestUser sender = funded(100);

        post("/api/transfers", sender.token(), newKey(),
                body(sender.walletId(), newUser().username(), "10", "  Tiền ăn trưa  "));

        assertThat(jdbc.queryForObject("SELECT t.note FROM transactions t JOIN users u ON u.id = t.initiator_user_id "
                + "WHERE u.username = ? AND t.type = 'TRANSFER'", String.class, sender.username()))
                .isEqualTo("Tiền ăn trưa");
    }

    @Test
    void aRetryReturnsTheFirstResultWithoutSendingAgain() {
        TestUser sender = funded(100);
        TestUser recipient = newUser();
        String key = newKey();
        JsonNode first = transfer(sender, recipient.username(), key, 100).getBody();
        // A new request would now be refused twice over: no money, and the recipient is locked
        lockWallet(recipient);

        ResponseEntity<JsonNode> retry = transfer(sender, recipient.username(), key, 100);
        // The same request written differently: a JSON integer and another letter case
        ResponseEntity<JsonNode> rewritten = post("/api/transfers", sender.token(), key,
                "{\"amount\":100,\"toUsername\":\"" + recipient.username().toUpperCase(Locale.ROOT)
                        + "\",\"fromWalletId\":\"" + sender.walletId().toUpperCase(Locale.ROOT) + "\"}");

        for (var response : new ResponseEntity[] { retry, rewritten }) {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isEqualTo(first);
        }
        assertThat(transferCount(sender)).isEqualTo(1);
        assertBalanceMatchesLedger(sender, 0);
        assertBalanceMatchesLedger(recipient, 100);
    }

    @Test
    void aKeyCannotBeReusedForADifferentRequest() {
        TestUser sender = funded(100);
        TestUser recipient = newUser();
        TestUser other = newUser();
        String key = newKey();
        transfer(sender, recipient.username(), key, 10);

        assertError(transfer(sender, recipient.username(), key, 11), HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
        assertError(transfer(sender, other.username(), key, 10), HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
        assertError(transfer(sender, "nobody-by-this-name", key, 10), HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
        assertError(post("/api/transfers", sender.token(), key,
                body(sender.walletId(), recipient.username(), "10", "added")),
                HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
        // Keys are shared with top-ups
        assertError(topUp(sender, key, 10), HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");

        assertThat(transferCount(sender)).isEqualTo(1);
        assertBalanceMatchesLedger(sender, 90);
        assertBalanceMatchesLedger(recipient, 10);
        assertBalanceMatchesLedger(other, 0);
    }

    private TestUser funded(long amount) {
        TestUser user = newUser();
        topUp(user, newKey(), amount);
        return user;
    }

    private String body(String fromWalletId, String toUsername, String amount, String note) {
        return "{\"fromWalletId\":\"" + fromWalletId + "\",\"toUsername\":\"" + toUsername + "\",\"amount\":\""
                + amount + "\"" + (note == null ? "" : ",\"note\":\"" + note + "\"") + "}";
    }
}
