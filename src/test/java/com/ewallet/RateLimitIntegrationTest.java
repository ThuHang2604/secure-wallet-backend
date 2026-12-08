package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import com.ewallet.security.RateLimiter;
import com.fasterxml.jackson.databind.JsonNode;

// Hour-long windows, so nothing is regained while a test runs
@TestPropertySource(properties = {
        "app.rate-limit.login-per-ip.requests=6", "app.rate-limit.login-per-ip.window=1h",
        "app.rate-limit.login-per-account.requests=3", "app.rate-limit.login-per-account.window=1h",
        "app.rate-limit.register-per-ip.requests=3", "app.rate-limit.register-per-ip.window=1h",
        "app.rate-limit.refresh-per-ip.requests=3", "app.rate-limit.refresh-per-ip.window=1h",
        "app.rate-limit.transfer-per-user.requests=3", "app.rate-limit.transfer-per-user.window=1h",
        "app.rate-limit.password-change-per-user.requests=3", "app.rate-limit.password-change-per-user.window=1h" })
class RateLimitIntegrationTest extends MoneyTestSupport {

    @Autowired
    private RateLimiter limiter;

    @BeforeEach
    void forgetEarlierRequests() {
        limiter.reset();
    }

    @Test
    void loginIsLimitedPerAccountWithoutLockingOutOthers() {
        for (int i = 0; i < 3; i++) {
            assertError(login("one@example.com"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        }

        // The same address in another spelling is the same account
        assertLimited(login(" ONE@example.com "), 1200);
        assertError(login("two@example.com"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
    }

    @Test
    void loginIsLimitedPerAddressAcrossAccounts() {
        for (int i = 0; i < 6; i++) {
            assertError(login("user" + i + "@example.com"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        }

        assertLimited(login("user6@example.com"), 600);
        // A forged header does not make it a different client
        assertLimited(send("/api/auth/login", credentials("user7@example.com"), "198.51.100.1"), 600);
    }

    @Test
    void aRefusedLoginIsNotAudited() {
        for (int i = 0; i < 3; i++) {
            login("audit-limit@example.com");
        }
        int before = auditedEvents();

        assertLimited(login("audit-limit@example.com"), 1200);

        assertThat(auditedEvents()).isEqualTo(before);
    }

    @Test
    void registrationCountsInvalidRequestsToo() {
        for (int i = 0; i < 3; i++) {
            assertError(send("/api/auth/register", Map.of(), null), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }

        assertLimited(send("/api/auth/register", Map.of(), null), 1200);
    }

    @Test
    void refreshIsLimited() {
        for (int i = 0; i < 3; i++) {
            assertError(send("/api/auth/refresh", null, null), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        }

        assertLimited(send("/api/auth/refresh", null, null), 1200);
        // Logout is never limited
        assertThat(send("/api/auth/logout", null, null).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void transfersAreLimitedPerUserAndARefusedOneMovesNothing() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 1000);
        topUp(bob, newKey(), 1000);
        for (int i = 0; i < 3; i++) {
            assertThat(transfer(alice, bob.username(), newKey(), 100).getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        assertLimited(transfer(alice, bob.username(), newKey(), 100), 1200);

        assertBalanceMatchesLedger(alice, 700);
        assertThat(transfer(bob, alice.username(), newKey(), 100).getStatusCode()).isEqualTo(HttpStatus.OK);
        // Reading is not limited
        assertThat(get("/api/transactions", alice.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void passwordChangesAreLimitedPerUser() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        for (int i = 0; i < 3; i++) {
            assertError(changePassword(alice, "not-the-password"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        }

        // Even the right password has to wait, or guessing would only be slowed for wrong ones
        assertLimited(changePassword(alice, "integration-test-pw"), 1200);
        assertError(changePassword(bob, "not-the-password"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
    }

    private ResponseEntity<JsonNode> changePassword(TestUser user, String currentPassword) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(user.token());
        return rest.exchange("/api/users/me/password", HttpMethod.PATCH, new HttpEntity<>(
                Map.of("currentPassword", currentPassword, "newPassword", "another-test-password"), headers),
                JsonNode.class);
    }

    private ResponseEntity<JsonNode> login(String email) {
        return send("/api/auth/login", credentials(email), null);
    }

    private static Map<String, String> credentials(String email) {
        return Map.of("email", email, "password", "not-the-password");
    }

    private ResponseEntity<JsonNode> send(String path, Object body, String forwardedFor) {
        HttpHeaders headers = new HttpHeaders();
        if (forwardedFor != null) {
            headers.set("X-Forwarded-For", forwardedFor);
        }
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }

    /** The wait is the time to regain one request, less whatever has passed since. */
    private void assertLimited(ResponseEntity<JsonNode> response, long retryAfter) {
        assertError(response, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        assertThat(Long.parseLong(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)))
                .isBetween(retryAfter - 60, retryAfter);
    }

    private int auditedEvents() {
        return jdbc.queryForObject("SELECT count(*) FROM audit_events", Integer.class);
    }
}
