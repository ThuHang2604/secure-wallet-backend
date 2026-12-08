package com.ewallet;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The rules the database enforces on money, whatever the application does. */
@Testcontainers
class LedgerMigrationTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    private JdbcTemplate jdbc;

    @BeforeEach
    void oneUserWithAWalletAndATopUp() {
        Flyway flyway = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .cleanDisabled(false)
                .load();
        flyway.clean();
        flyway.migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        jdbc.update("INSERT INTO users (username, email, password_hash, is_active, role, created_at, updated_at) "
                + "VALUES ('rosa', 'rosa@example.com', 'unused', true, 'USER', now(), now())");
        jdbc.update("INSERT INTO wallets (public_id, user_id, currency, balance, status, created_at, updated_at) "
                + "SELECT gen_random_uuid(), id, 'VND', 100, 'ACTIVE', now(), now() FROM users");
        insertTransaction("TX1", "key-1", "100");
        insertEntry("CREDIT", "100", "100");
    }

    @Test
    void fractionsAreRejectedEverywhere() {
        assertViolates("wallets_balance_whole_check", () -> jdbc.update("UPDATE wallets SET balance = 0.5"));
        assertViolates("transactions_amount_whole_check", () -> insertTransaction("TX2", "key-2", "1.50"));
        assertViolates("ledger_entries_amount_whole_check", () -> insertEntry("DEBIT", "0.50", "100"));
        assertViolates("ledger_entries_balance_after_whole_check", () -> insertEntry("DEBIT", "1", "99.50"));
    }

    @Test
    void amountsMustBePositiveAndBalancesNotNegative() {
        for (String amount : new String[] { "0", "-1" }) {
            assertViolates("transactions_amount_check", () -> insertTransaction("TX2", "key-2", amount));
            assertViolates("ledger_entries_amount_check", () -> insertEntry("DEBIT", amount, "100"));
        }
        assertViolates("ledger_entries_balance_after_check", () -> insertEntry("DEBIT", "101", "-1"));
    }

    @Test
    void idempotencyKeysAndReferencesAreUnique() {
        assertViolates("transactions_idempotency_key", () -> insertTransaction("TX2", "key-1", "100"));
        assertViolates("transactions_reference_key", () -> insertTransaction("TX1", "key-2", "100"));
    }

    @Test
    void ledgerEntriesCannotBeChangedOrRemoved() {
        for (String sql : new String[] { "UPDATE ledger_entries SET amount = 1", "DELETE FROM ledger_entries",
                "TRUNCATE ledger_entries" }) {
            assertViolates("append-only", () -> jdbc.execute(sql));
        }
    }

    private void assertViolates(String constraint, ThrowingCallable statement) {
        assertThatThrownBy(statement)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    private void insertTransaction(String reference, String key, String amount) {
        jdbc.update("INSERT INTO transactions (public_id, reference, type, status, amount, currency, "
                + "initiator_user_id, idempotency_key, request_hash, created_at) "
                + "SELECT gen_random_uuid(), ?, 'TOP_UP', 'COMPLETED', ?::numeric, 'VND', id, ?, 'unused', now() "
                + "FROM users", reference, amount, key);
    }

    private void insertEntry(String direction, String amount, String balanceAfter) {
        jdbc.update("INSERT INTO ledger_entries (transaction_id, wallet_id, direction, amount, balance_after) "
                + "SELECT t.id, w.id, ?, ?::numeric, ?::numeric FROM transactions t, wallets w "
                + "WHERE t.reference = 'TX1'", direction, amount, balanceAfter);
    }
}
