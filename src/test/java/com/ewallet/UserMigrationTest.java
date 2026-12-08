package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Migrations that depend on existing data, which the other tests (empty databases) never have. */
@Testcontainers
class UserMigrationTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    private JdbcTemplate jdbc;

    @BeforeEach
    void startAtVersion1() {
        flyway("1").clean();
        flyway("1").migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    @Test
    void storedEmailsAreTrimmedAndLowercased() {
        insert("ivan", " Ivan@Example.COM ");
        insert("judy", "judy@example.com");

        flyway("2").migrate();

        assertThat(emails()).containsExactly("ivan@example.com", "judy@example.com");
    }

    @Test
    void accountsDifferingOnlyByCaseStopTheMigrationUnchanged() {
        insert("kim", "Kim@example.com");
        insert("kim2", "kim@example.com");

        assertThatThrownBy(() -> flyway("2").migrate()).isInstanceOf(FlywayException.class);

        assertThat(emails()).containsExactly("Kim@example.com", "kim@example.com");
    }

    @Test
    void usernamesBecomeUniqueIgnoringCaseAndKeepTheirCase() {
        insert("Liam", "liam@example.com");

        flyway("3").migrate();

        assertThat(usernames()).containsExactly("Liam");
        assertThatThrownBy(() -> insert("LIAM", "other@example.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void usernamesDifferingOnlyByCaseStopTheMigrationUnchanged() {
        insert("Mia", "mia@example.com");
        insert("mia", "mia2@example.com");

        assertThatThrownBy(() -> flyway("3").migrate()).isInstanceOf(FlywayException.class);

        assertThat(usernames()).containsExactly("Mia", "mia");
        assertThat(flyway("3").info().current().getVersion().getVersion()).isEqualTo("2");
    }

    @Test
    void existingUsersGetOneEmptyWalletEach() {
        insert("nina", "nina@example.com");
        insert("omar", "omar@example.com");
        jdbc.update("UPDATE users SET is_active = false WHERE username = 'omar'");

        flyway("4").migrate();

        assertThat(jdbc.queryForList("SELECT u.username || ' ' || w.currency || ' ' || w.balance || ' ' || w.status "
                + "FROM wallets w JOIN users u ON u.id = w.user_id ORDER BY u.id", String.class))
                .containsExactly("nina VND 0.00 ACTIVE", "omar VND 0.00 ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT public_id) FROM wallets", Integer.class)).isEqualTo(2);
    }

    @Test
    void walletsRejectANegativeBalanceAndASecondWalletForTheSameUser() {
        insert("pia", "pia@example.com");
        flyway("4").migrate();

        assertThatThrownBy(() -> jdbc.update("UPDATE wallets SET balance = -0.01"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("wallets_balance_check");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO wallets (public_id, user_id, currency, status, "
                + "created_at, updated_at) SELECT gen_random_uuid(), id, 'VND', 'ACTIVE', now(), now() FROM users"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("wallets_user_id_key");
    }

    private List<String> usernames() {
        return jdbc.queryForList("SELECT username FROM users ORDER BY id", String.class);
    }

    private Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .target(target)
                .cleanDisabled(false)
                .load();
    }

    private void insert(String username, String email) {
        jdbc.update("INSERT INTO users (username, email, password_hash, is_active, role, created_at, updated_at) "
                + "VALUES (?, ?, 'unused', true, 'USER', now(), now())", username, email);
    }

    private List<String> emails() {
        return jdbc.queryForList("SELECT email FROM users ORDER BY id", String.class);
    }
}
