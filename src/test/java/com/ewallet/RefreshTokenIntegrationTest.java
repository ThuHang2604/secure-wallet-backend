package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class RefreshTokenIntegrationTest extends MoneyTestSupport {

    private static final String PASSWORD = "refresh-test-password";

    private String email;

    @BeforeEach
    void anAccount() {
        String username = "r" + UUID.randomUUID().toString().substring(0, 12);
        email = username + "@example.com";
        rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", PASSWORD), String.class);
    }

    @Test
    void loginSetsACookieThatScriptsAndOtherSitesCannotUse() {
        String cookie = login().getHeaders().getFirst(HttpHeaders.SET_COOKIE);

        assertThat(cookie.split("; "))
                .contains("Path=/api/auth", "Max-Age=604800", "Secure", "HttpOnly", "SameSite=Strict")
                .noneMatch(attribute -> attribute.startsWith("Domain"));
    }

    @Test
    void onlyAHashOfTheTokenIsStored() {
        String token = tokenOf(login());

        assertThat(jdbc.queryForList("SELECT token_hash FROM refresh_tokens t "
                + "JOIN refresh_token_families f ON f.id = t.family_id JOIN users u ON u.id = f.user_id "
                + "WHERE u.email = ?", String.class, email))
                .singleElement()
                .satisfies(hash -> assertThat(hash).matches("[0-9a-f]{64}").doesNotContain(token));
    }

    @Test
    void refreshReturnsANewAccessTokenAndANewCookie() {
        String first = tokenOf(login());

        ResponseEntity<JsonNode> refreshed = refresh(first);

        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refreshed.getBody().get("email").asText()).isEqualTo(email);
        assertThat(get("/api/auth/me", refreshed.getBody().get("token").asText()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String second = tokenOf(refreshed);
        assertThat(second).isNotEqualTo(first);
        // And the new one rotates in turn
        assertThat(refresh(second).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void reusingAnOldTokenEndsThatSessionAndNoOther() {
        String stolen = tokenOf(login());
        String otherDevice = tokenOf(login());
        ResponseEntity<JsonNode> rotated = refresh(stolen);
        String current = tokenOf(rotated);
        endRetryGrace();

        assertRefused(refresh(stolen));

        assertError(get("/api/auth/me", accessTokenOf(rotated)), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");

        assertRefused(refresh(current));
        assertThat(refresh(otherDevice).getStatusCode()).isEqualTo(HttpStatus.OK);
        // Recorded once: later attempts on a dead family are just refused
        assertRefused(refresh(stolen));
        assertThat(sessionEvents()).containsExactly("REFRESH_REUSE FAILURE");
    }

    @Test
    void aRetryWhoseFirstAnswerWasLostKeepsTheSession() {
        String token = tokenOf(login());
        refresh(token);

        ResponseEntity<JsonNode> retried = refresh(token);

        assertThat(retried.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/api/auth/me", accessTokenOf(retried)).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refresh(tokenOf(retried)).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(sessionEvents()).isEmpty();
    }

    @Test
    void aTokenReplacedByARetryCountsAsUsed() {
        String token = tokenOf(login());
        String replaced = tokenOf(refresh(token));
        String current = tokenOf(refresh(token));
        endRetryGrace();

        // Two holders of one token: whoever lost the race gives the copy away at their next refresh
        assertRefused(refresh(replaced));

        assertRefused(refresh(current));
        assertThat(sessionEvents()).containsExactly("REFRESH_REUSE FAILURE");
    }

    @Test
    void aRetryDoesNotReopenAClosedSession() {
        String token = tokenOf(login());
        logout(tokenOf(refresh(token)));

        assertRefused(refresh(token));
    }

    @Test
    void simultaneousRefreshesLeaveOneUsableToken() {
        String token = tokenOf(login());

        List<ResponseEntity<JsonNode>> responses = concurrently(5, i -> refresh(token));

        assertThat(responses).allMatch(response -> response.getStatusCode() == HttpStatus.OK);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE used_at IS NULL AND family_id IN "
                + familiesOfThisAccount(), Integer.class, email)).isEqualTo(1);
    }

    @Test
    void aReplayRacingARotationLeavesNoWorkingToken() {
        for (int attempt = 0; attempt < 10; attempt++) {
            String old = tokenOf(login());
            String current = tokenOf(refresh(old));
            endRetryGrace();

            List<ResponseEntity<JsonNode>> responses = concurrently(2, i -> refresh(i == 0 ? old : current));

            assertRefused(responses.get(0));
            if (responses.get(1).getStatusCode() == HttpStatus.OK) {
                assertRefused(refresh(tokenOf(responses.get(1))));
            }
        }
    }

    @Test
    void anExpiredTokenIsRefused() {
        String token = tokenOf(login());
        jdbc.update("UPDATE refresh_tokens SET expires_at = now() - interval '1 second' WHERE family_id IN "
                + familiesOfThisAccount(), email);

        assertRefused(refresh(token));
        assertThat(sessionEvents()).isEmpty();
    }

    @Test
    void rotatingDoesNotExtendASessionPastItsLimit() {
        String token = tokenOf(login());
        jdbc.update("UPDATE refresh_token_families SET expires_at = now() + interval '1 hour' WHERE id IN "
                + familiesOfThisAccount(), email);

        String cookie = refresh(token).getHeaders().getFirst(HttpHeaders.SET_COOKIE);

        long maxAge = Long.parseLong(cookie.replaceAll(".*Max-Age=(\\d+).*", "$1"));
        assertThat(maxAge).isBetween(3500L, 3600L);
    }

    @Test
    void logoutEndsTheSessionAndClearsTheCookie() {
        ResponseEntity<JsonNode> session = login();
        String token = tokenOf(session);
        String otherSession = accessTokenOf(login());

        ResponseEntity<JsonNode> response = logout(token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
                .startsWith("refresh_token=;")
                .contains("Max-Age=0", "Path=/api/auth");
        assertRefused(refresh(token));
        assertError(get("/api/auth/me", accessTokenOf(session)), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertThat(get("/api/auth/me", otherSession).getStatusCode()).isEqualTo(HttpStatus.OK);
        // Repeating it is harmless
        assertThat(logout(token).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(sessionEvents()).containsExactly("LOGOUT SUCCESS");
    }

    @Test
    void logoutWithoutASessionStillSucceeds() {
        assertThat(logout(null).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(logout("not-a-token").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void aMissingOrUnknownTokenIsRefused() {
        assertRefused(refresh(null));
        assertRefused(refresh("not-a-token"));
    }

    @Test
    void aDisabledAccountCannotRefresh() {
        String token = tokenOf(login());
        jdbc.update("UPDATE users SET is_active = false WHERE email = ?", email);

        assertRefused(refresh(token));
    }

    @Test
    void anExpiredAccessTokenDoesNotBlockRefreshOrLogout() {
        String token = tokenOf(login());

        ResponseEntity<JsonNode> refreshed = withCookie("/api/auth/refresh", token, "stale.access.token");

        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(withCookie("/api/auth/logout", tokenOf(refreshed), "stale.access.token").getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
    }

    private ResponseEntity<JsonNode> login() {
        return rest.postForEntity("/api/auth/login", Map.of("email", email, "password", PASSWORD), JsonNode.class);
    }

    private ResponseEntity<JsonNode> refresh(String token) {
        return withCookie("/api/auth/refresh", token, null);
    }

    private ResponseEntity<JsonNode> logout(String token) {
        return withCookie("/api/auth/logout", token, null);
    }

    private ResponseEntity<JsonNode> withCookie(String path, String refreshToken, String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        if (refreshToken != null) {
            headers.set(HttpHeaders.COOKIE, "refresh_token=" + refreshToken);
        }
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(headers), JsonNode.class);
    }

    private static String tokenOf(ResponseEntity<JsonNode> response) {
        String cookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(cookie).as(String.valueOf(response.getBody())).startsWith("refresh_token=");
        return cookie.substring("refresh_token=".length(), cookie.indexOf(';'));
    }

    private static String accessTokenOf(ResponseEntity<JsonNode> response) {
        return response.getBody().get("token").asText();
    }

    private void assertRefused(ResponseEntity<JsonNode> response) {
        assertError(response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
    }

    /** Makes every use so far too old to be taken for a retry. */
    private void endRetryGrace() {
        jdbc.update("UPDATE refresh_tokens SET used_at = used_at - interval '11 seconds' WHERE family_id IN "
                + familiesOfThisAccount(), email);
    }

    private static String familiesOfThisAccount() {
        return "(SELECT f.id FROM refresh_token_families f JOIN users u ON u.id = f.user_id WHERE u.email = ?)";
    }

    private List<String> sessionEvents() {
        return jdbc.queryForList("SELECT a.action || ' ' || a.outcome FROM audit_events a "
                + "JOIN users u ON u.id = a.actor_user_id WHERE u.email = ? "
                + "AND a.action IN ('LOGOUT', 'REFRESH_REUSE') ORDER BY a.id", String.class, email);
    }
}
