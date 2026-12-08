package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Makes the database itself fail in the middle of a transfer. The triggers name the recipient's
 * wallet, so nothing else in the shared database is affected.
 */
class TransferRollbackIntegrationTest extends MoneyTestSupport {

    private TestUser sender;
    private TestUser recipient;
    private long recipientWallet;

    @BeforeEach
    void aSenderWithMoney() {
        sender = newUser();
        recipient = newUser();
        topUp(sender, newKey(), 1000);
        recipientWallet = jdbc.queryForObject("SELECT id FROM wallets WHERE public_id = ?::uuid", Long.class,
                recipient.walletId());
        jdbc.execute("CREATE OR REPLACE FUNCTION test_fail() RETURNS trigger LANGUAGE plpgsql AS "
                + "$$ BEGIN RAISE EXCEPTION 'injected failure'; END $$");
    }

    @AfterEach
    void removeTriggers() {
        jdbc.execute("DROP TRIGGER IF EXISTS test_fail_credit ON ledger_entries");
        jdbc.execute("DROP TRIGGER IF EXISTS test_fail_commit ON wallets");
    }

    @Test
    void aFailureWritingTheCreditUndoesTheDebit() {
        // The transaction row and the DEBIT entry have been inserted by now
        jdbc.execute("CREATE TRIGGER test_fail_credit BEFORE INSERT ON ledger_entries FOR EACH ROW "
                + "WHEN (NEW.wallet_id = " + recipientWallet + ") EXECUTE FUNCTION test_fail()");

        assertNothingHappensAndARetryWorks();
    }

    @Test
    void aFailureAtCommitUndoesBothWalletsAndTheLedger() {
        // Deferred: runs at commit, after both balances and both entries have been written
        jdbc.execute("CREATE CONSTRAINT TRIGGER test_fail_commit AFTER UPDATE ON wallets "
                + "DEFERRABLE INITIALLY DEFERRED FOR EACH ROW "
                + "WHEN (NEW.id = " + recipientWallet + ") EXECUTE FUNCTION test_fail()");

        assertNothingHappensAndARetryWorks();
    }

    private void assertNothingHappensAndARetryWorks() {
        String key = newKey();

        assertError(transfer(sender, recipient.username(), key, 400),
                HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");

        assertBalanceMatchesLedger(sender, 1000);
        assertBalanceMatchesLedger(recipient, 0);
        assertThat(entryCount(sender)).isEqualTo(1); // the top-up
        assertThat(entryCount(recipient)).isZero();
        assertThat(transferCount(sender)).isZero();

        removeTriggers();
        assertThat(transfer(sender, recipient.username(), key, 400).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertBalanceMatchesLedger(sender, 600);
        assertBalanceMatchesLedger(recipient, 400);
    }
}
