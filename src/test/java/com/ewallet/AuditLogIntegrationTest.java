package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import com.ewallet.entity.AuditAction;
import com.ewallet.service.AuditLog;
import com.ewallet.web.RequestIdFilter;

class AuditLogIntegrationTest extends MoneyTestSupport {

    private static final String PASSWORD = "audit-test-password";

    @Autowired
    private AuditLog auditLog;

    @Test
    void registrationAndLoginAreRecordedUnderTheRequestId() {
        String name = "audit-reg";
        String email = name + "@example.com";

        send("/api/auth/register", "req-register", Map.of("username", name, "email", email, "password", PASSWORD));
        send("/api/auth/login", "req-login", Map.of("email", email, "password", PASSWORD));
        send("/api/auth/login", "req-wrong-password", Map.of("email", email, "password", "not-the-password"));

        long userId = userId(name);
        assertThat(events("req-register")).containsExactly("REGISTER SUCCESS " + userId);
        assertThat(events("req-login")).containsExactly("LOGIN SUCCESS " + userId);
        assertThat(events("req-wrong-password")).containsExactly("LOGIN FAILURE " + userId);
    }

    @Test
    void attemptsWithoutAnAccountHaveNoActor() {
        TestUser taken = newUser();

        send("/api/auth/login", "req-unknown-email",
                Map.of("email", "nobody@example.com", "password", PASSWORD));
        send("/api/auth/register", "req-duplicate",
                Map.of("username", taken.username(), "email", "other@example.com", "password", PASSWORD));

        assertThat(events("req-unknown-email")).containsExactly("LOGIN FAILURE null");
        assertThat(events("req-duplicate")).containsExactly("REGISTER FAILURE null");
    }

    @Test
    void aLoginToADisabledAccountIsAFailure() {
        String name = "audit-disabled";
        String email = name + "@example.com";
        send("/api/auth/register", "req-disabled-register",
                Map.of("username", name, "email", email, "password", PASSWORD));
        jdbc.update("UPDATE users SET is_active = false WHERE username = ?", name);

        send("/api/auth/login", "req-disabled-login", Map.of("email", email, "password", PASSWORD));

        assertThat(events("req-disabled-login")).containsExactly("LOGIN FAILURE " + userId(name));
    }

    @Test
    void moneyActionsAreRecordedWhetherTheyWorkOrNot() {
        TestUser alice = newUser();
        TestUser bob = newUser();

        String topUpReference = topUp(alice, newKey(), 1000).getBody().get("reference").asText();
        String key = newKey();
        String transferReference = transfer(alice, bob.username(), key, 300).getBody().get("reference").asText();
        transfer(alice, bob.username(), key, 300); // a retry moves nothing and is not recorded again
        transfer(alice, bob.username(), newKey(), 5000);
        topUp(alice, newKey(), 999_999_999);

        assertThat(moneyEvents(alice)).containsExactly("TOP_UP SUCCESS", "TRANSFER SUCCESS", "TRANSFER FAILURE",
                "TOP_UP FAILURE");
        // Only a success points to a transaction
        assertThat(references(alice)).containsExactly(topUpReference, transferReference, null, null);
        // The recipient did nothing
        assertThat(moneyEvents(bob)).isEmpty();
    }

    @Test
    void noMoneyMovesIfTheAuditRecordCannotBeWritten() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 1000);
        // Refuses only this sender's success records, so the shared database is otherwise unaffected
        jdbc.execute("CREATE OR REPLACE FUNCTION test_fail_audit() RETURNS trigger LANGUAGE plpgsql AS "
                + "$$ BEGIN RAISE EXCEPTION 'injected failure'; END $$");
        jdbc.execute("CREATE TRIGGER test_fail_audit BEFORE INSERT ON audit_events FOR EACH ROW "
                + "WHEN (NEW.actor_user_id = " + userId(alice.username()) + " AND NEW.outcome = 'SUCCESS') "
                + "EXECUTE FUNCTION test_fail_audit()");
        try {
            assertError(transfer(alice, bob.username(), newKey(), 400), HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_ERROR");
            assertError(topUp(alice, newKey(), 400), HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
        } finally {
            jdbc.execute("DROP TRIGGER test_fail_audit ON audit_events");
        }

        assertBalanceMatchesLedger(alice, 1000);
        assertBalanceMatchesLedger(bob, 0);
        assertThat(transferCount(alice)).isZero();
        assertThat(moneyEvents(alice)).containsExactly("TOP_UP SUCCESS", "TRANSFER FAILURE", "TOP_UP FAILURE");
    }

    @Test
    void theLogHoldsNoEmailsPasswordsOrTokens() {
        newUser();

        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_name = 'audit_events'", String.class)).containsExactlyInAnyOrder(
                        "id", "actor_user_id", "action", "outcome", "request_id",
                        "transaction_reference", "created_at", "target_user_id", "reason");
    }

    @Test
    void adminActionsKeepTheirTargetAndReason() {
        long admin = userId(newUser().username());
        long target = userId(newUser().username());

        MDC.put(RequestIdFilter.ATTRIBUTE, "req-admin");
        try {
            auditLog.adminSuccess(AuditAction.USER_LOCK, admin, target, "Reported stolen");
            auditLog.adminFailure(AuditAction.WALLET_LOCK, admin, null, "No such user");
        } finally {
            MDC.remove(RequestIdFilter.ATTRIBUTE);
        }

        assertThat(jdbc.queryForList("SELECT concat_ws('|', action, outcome, actor_user_id, "
                + "coalesce(target_user_id::text, 'null'), reason) FROM audit_events "
                + "WHERE request_id = 'req-admin' ORDER BY id", String.class))
                .containsExactly("USER_LOCK|SUCCESS|" + admin + "|" + target + "|Reported stolen",
                        "WALLET_LOCK|FAILURE|" + admin + "|null|No such user");
    }

    @Test
    void theDatabaseRequiresAReasonAndATargetOfAdminActionsOnly() {
        long user = userId(newUser().username());

        assertRefused("USER_LOCK", user, null, "audit_events_reason_check");
        assertRefused("LOGIN", null, "why", "audit_events_reason_check");
        assertRefused("USER_UNLOCK", null, "why", "audit_events_target_check");
        assertRefused("LOGIN", user, null, "audit_events_target_check");
    }

    @Test
    void eventsCannotBeChangedOrRemoved() {
        newUser();

        for (String sql : new String[] { "UPDATE audit_events SET outcome = 'SUCCESS'", "DELETE FROM audit_events",
                "TRUNCATE audit_events" }) {
            assertThatThrownBy(() -> jdbc.execute(sql))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("append-only");
        }
    }

    private void assertRefused(String action, Long target, String reason, String constraint) {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO audit_events "
                + "(action, outcome, request_id, target_user_id, reason, created_at) "
                + "VALUES (?, 'SUCCESS', 'req-refused', ?, ?, now())", action, target, reason))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    private void send(String path, String requestId, Map<String, String> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Request-Id", requestId);
        rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private long userId(String username) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, username);
    }

    private List<String> events(String requestId) {
        return jdbc.queryForList("SELECT action || ' ' || outcome || ' ' || coalesce(actor_user_id::text, 'null') "
                + "FROM audit_events WHERE request_id = ? ORDER BY id", String.class, requestId);
    }

    private List<String> references(TestUser user) {
        return jdbc.queryForList("SELECT transaction_reference FROM audit_events WHERE actor_user_id = ? "
                + "AND action IN ('TOP_UP', 'TRANSFER') ORDER BY id", String.class, userId(user.username()));
    }

    private List<String> moneyEvents(TestUser user) {
        return jdbc.queryForList("SELECT action || ' ' || outcome FROM audit_events WHERE actor_user_id = ? "
                + "AND action IN ('TOP_UP', 'TRANSFER') ORDER BY id", String.class, userId(user.username()));
    }
}
