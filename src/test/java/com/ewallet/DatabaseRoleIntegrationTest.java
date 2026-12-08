package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * What the application's own connection may do. That the grants are enough is shown by every other
 * integration test, which runs the application under the same role.
 */
@SpringBootTest
@Import(TestcontainersConfig.class)
class DatabaseRoleIntegrationTest {

    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    // The application's connection pool
    @Autowired
    private JdbcTemplate app;

    @Autowired
    private PostgreSQLContainer<?> postgres;

    @Test
    void theApplicationConnectsAsAnUnprivilegedRoleThatOwnsNothing() {
        assertThat(app.queryForObject("SELECT current_user", String.class)).isEqualTo("ewallet_app");
        assertThat(app.queryForObject("SELECT rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls "
                + "OR rolreplication FROM pg_roles WHERE rolname = current_user", Boolean.class)).isFalse();
        assertThat(app.queryForObject("SELECT count(*) FROM pg_class c JOIN pg_roles r ON r.oid = c.relowner "
                + "WHERE r.rolname = current_user", Integer.class)).isZero();
    }

    @Test
    void theGrantsAreExactlyTheseAndNoMore() {
        JdbcTemplate owner = TestcontainersConfig.ownerJdbc(postgres);

        assertThat(owner.queryForList("SELECT table_name || ' ' || privilege_type FROM "
                + "information_schema.role_table_grants WHERE grantee = 'ewallet_app'", String.class))
                .containsExactlyInAnyOrder(
                        "users SELECT", "users INSERT",
                        "wallets SELECT", "wallets INSERT",
                        "transactions SELECT", "transactions INSERT",
                        "ledger_entries SELECT", "ledger_entries INSERT",
                        "audit_events SELECT", "audit_events INSERT",
                        "refresh_token_families SELECT", "refresh_token_families INSERT",
                        "refresh_tokens SELECT", "refresh_tokens INSERT");
        assertThat(owner.queryForList("SELECT table_name || '.' || column_name FROM "
                + "information_schema.column_privileges WHERE grantee = 'ewallet_app' "
                + "AND privilege_type = 'UPDATE'", String.class))
                .containsExactlyInAnyOrder("wallets.balance", "wallets.status", "wallets.version",
                        "wallets.updated_at", "refresh_token_families.revoked_at", "refresh_tokens.used_at",
                        "users.display_name", "users.password_hash", "users.updated_at");
    }

    @Test
    void historyCannotBeRewritten() {
        for (String table : new String[] { "ledger_entries", "audit_events" }) {
            assertDenied("UPDATE " + table + " SET id = id");
            assertDenied("DELETE FROM " + table);
            assertDenied("TRUNCATE " + table);
        }
    }

    @Test
    void theProtectionsCannotBeSwitchedOff() {
        assertDenied("ALTER TABLE ledger_entries DISABLE TRIGGER ledger_entries_append_only");
        assertDenied("DROP TRIGGER audit_events_append_only ON audit_events");
        assertDenied("SET session_replication_role = replica");
        assertDenied("CREATE OR REPLACE FUNCTION reject_ledger_change() RETURNS trigger LANGUAGE plpgsql "
                + "AS 'BEGIN RETURN NULL; END'");
        assertDenied("GRANT UPDATE ON ledger_entries TO ewallet_app WITH GRANT OPTION",
                "UPDATE ledger_entries SET id = id");
        assertDenied("SET ROLE " + postgres.getUsername());
    }

    @Test
    void nothingElseCanBeChangedEither() {
        assertDenied("CREATE TABLE extra (id int)");
        assertDenied("DROP TABLE users");
        assertDenied("UPDATE users SET role = 'ADMIN'");
        assertDenied("UPDATE users SET email = 'x@example.com'");
        assertDenied("UPDATE users SET username = 'x'");
        assertDenied("UPDATE users SET is_active = true");
        assertDenied("UPDATE transactions SET amount = 1");
        assertDenied("UPDATE wallets SET user_id = 1");
        assertDenied("DELETE FROM wallets");
        assertDenied("DELETE FROM refresh_tokens");
        assertDenied("SELECT * FROM flyway_schema_history");
    }

    private void assertDenied(String sql) {
        Throwable thrown = catchThrowable(() -> app.execute(sql));

        assertThat(thrown).as(sql).isNotNull();
        assertThat(NestedExceptionUtils.getMostSpecificCause(thrown))
                .as(sql)
                .isInstanceOfSatisfying(SQLException.class,
                        e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    // For GRANT, which PostgreSQL only warns about when it grants nothing
    private void assertDenied(String attempt, String thenStillDenied) {
        catchThrowable(() -> app.execute(attempt));
        assertDenied(thenStillDenied);
    }
}
