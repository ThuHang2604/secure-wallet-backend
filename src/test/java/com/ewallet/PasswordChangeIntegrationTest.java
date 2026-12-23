package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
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
import org.springframework.test.context.TestPropertySource;

import com.fasterxml.jackson.databind.JsonNode;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

// A fixed key, to sign a token by hand: the shared random one differs each time it is read
@TestPropertySource(properties = "jwt.secret=" + PasswordChangeIntegrationTest.SECRET)
class PasswordChangeIntegrationTest extends MoneyTestSupport {

    static final String SECRET = "test-only-signing-key-for-hand-made-tokens";

    private static final String OLD = "the-first-password";
    private static final String NEW = "the-second-password";

    private String email;

    private record Login(String accessToken, String refreshToken) {
    }

    @BeforeEach
    void anAccount() {
        String username = "p" + UUID.randomUUID().toString().substring(0, 12);
        email = username + "@example.com";
        rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", OLD), String.class);
    }

    @Test
    void onlyTheNewPasswordLogsIn() {
        assertThat(change(login().accessToken(), OLD, NEW).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertError(tryLogin(OLD), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        assertThat(tryLogin(NEW).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(events()).containsExactly("SUCCESS");
    }

    @Test
    void otherSessionsCanNoLongerRefreshButThisOneCan() {
        Login phone = login();
        Login laptop = login();
        // The session keeps its name through a refresh
        Login current = loginFrom(refresh(login().refreshToken()));

        change(current.accessToken(), OLD, NEW);

        assertError(refresh(phone.refreshToken()), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertError(refresh(laptop.refreshToken()), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertThat(refresh(current.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertError(get("/api/users/me", phone.accessToken()), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertThat(get("/api/users/me", current.accessToken()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void anotherUsersSessionsAreUntouched() {
        Login mine = login();
        TestUser other = newUser();
        Login theirs = loginFrom(rest.postForEntity("/api/auth/login",
                Map.of("email", other.username() + "@example.com", "password", "integration-test-pw"),
                JsonNode.class));

        change(mine.accessToken(), OLD, NEW);

        assertThat(refresh(theirs.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aTokenThatNamesNoSessionIsRefused() {
        Login session = login();

        // As issued before access tokens named their session
        assertError(change(tokenWithoutSession(), OLD, NEW), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");

        assertThat(refresh(session.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tryLogin(OLD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aWrongCurrentPasswordChangesNothing() {
        Login other = login();
        Login current = login();

        assertError(change(current.accessToken(), "not-the-password", NEW),
                HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");

        assertThat(refresh(other.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tryLogin(OLD).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(events()).containsExactly("FAILURE");
    }

    @Test
    void theNewPasswordFollowsTheRules() {
        String token = login().accessToken();

        for (String bad : new String[] { "short", "x".repeat(73), "ễ".repeat(25), OLD }) {
            assertError(change(token, OLD, bad), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }
        assertThat(tryLogin(OLD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void ofSimultaneousChangesOnlyOneSucceeds() {
        String token = login().accessToken();

        List<ResponseEntity<JsonNode>> responses = concurrently(4, i -> change(token, OLD, NEW + i));

        assertThat(responses).filteredOn(r -> r.getStatusCode() == HttpStatus.NO_CONTENT).hasSize(1);
        assertThat(responses).filteredOn(r -> r.getStatusCode() == HttpStatus.UNAUTHORIZED).hasSize(3);
    }

    @Test
    void aLoginRacingTheChangeLeavesNoSessionBehind() {
        String password = OLD;
        for (int attempt = 0; attempt < 10; attempt++) {
            String from = password;
            String to = NEW + attempt;
            String token = loginFrom(tryLogin(from)).accessToken();

            List<ResponseEntity<JsonNode>> responses = concurrently(2,
                    i -> i == 0 ? change(token, from, to) : tryLogin(from));

            assertThat(responses.get(0).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
            // Either it was refused, or it came first and the change then revoked it
            if (responses.get(1).getStatusCode() == HttpStatus.OK) {
                assertError(refresh(loginFrom(responses.get(1)).refreshToken()),
                        HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
            }
            password = to;
        }
    }

    private ResponseEntity<JsonNode> change(String accessToken, String current, String next) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return rest.exchange("/api/users/me/password", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("currentPassword", current, "newPassword", next), headers), JsonNode.class);
    }

    private ResponseEntity<JsonNode> tryLogin(String password) {
        return rest.postForEntity("/api/auth/login", Map.of("email", email, "password", password), JsonNode.class);
    }

    private Login login() {
        return loginFrom(tryLogin(OLD));
    }

    private static Login loginFrom(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String cookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        return new Login(response.getBody().get("token").asText(),
                cookie.substring("refresh_token=".length(), cookie.indexOf(';')));
    }

    private ResponseEntity<JsonNode> refresh(String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, "refresh_token=" + refreshToken);
        return rest.exchange("/api/auth/refresh", HttpMethod.POST, new HttpEntity<>(headers), JsonNode.class);
    }

    private String tokenWithoutSession() {
        return Jwts.builder()
                .issuer("secure-wallet-backend")
                .audience().add("secure-wallet-api").and()
                .subject(email)
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();
    }

    private List<String> events() {
        return jdbc.queryForList("SELECT a.outcome FROM audit_events a JOIN users u ON u.id = a.actor_user_id "
                + "WHERE u.email = ? AND a.action = 'PASSWORD_CHANGE' ORDER BY a.id", String.class, email);
    }
}
