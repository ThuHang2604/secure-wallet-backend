package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** V2 runs against existing data, which the other tests (empty databases) never have. */
@Testcontainers
class EmailMigrationTest {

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
