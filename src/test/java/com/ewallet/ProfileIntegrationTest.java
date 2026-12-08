package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class ProfileIntegrationTest extends MoneyTestSupport {

    private static final String NAME = "Nguyễn Thị Minh Khai";

    @Test
    void aNewUserHasNoDisplayName() {
        TestUser user = newUser();

        JsonNode profile = get("/api/users/me", user.token()).getBody();

        assertThat(profile.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("username", "email", "role", "displayName");
        assertThat(profile.get("username").asText()).isEqualTo(user.username());
        assertThat(profile.get("displayName").isNull()).isTrue();
    }

    @Test
    void vietnameseNamesAreStoredComposedAndTrimmed() {
        TestUser user = newUser();
        // As some keyboards send it: the accents as separate characters
        String decomposed = Normalizer.normalize(NAME, Normalizer.Form.NFD);

        ResponseEntity<JsonNode> response = rename(user, "  " + decomposed + "  ");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("displayName").asText()).isEqualTo(NAME);
        assertThat(get("/api/users/me", user.token()).getBody().get("displayName").asText()).isEqualTo(NAME);
    }

    @Test
    void theLimitIsOneHundredCharactersHoweverManyBytesTheyTake() {
        TestUser user = newUser();

        for (String longest : new String[] { "ễ".repeat(100), "😀".repeat(100),
                Normalizer.normalize("ễ".repeat(100), Normalizer.Form.NFD) }) {
            assertThat(rename(user, longest).getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        assertError(rename(user, "a".repeat(101)), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
    }

    @Test
    void blankAndDisguisingNamesAreRefused() {
        TestUser user = newUser();
        rename(user, NAME);

        // Empty, spaces, then as JSON escapes: a null character, a line break, a right-to-left
        // override and half an emoji
        for (String name : new String[] { "", "   ", "a\\u0000b", "a\\nb", "a\\u202Eb", "a\\uD83D" }) {
            assertError(patch(user, "{\"displayName\":\"" + name + "\"}"),
                    HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }
        assertError(patch(user, "{}"), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        assertThat(get("/api/users/me", user.token()).getBody().get("displayName").asText()).isEqualTo(NAME);
    }

    @Test
    void nothingButTheDisplayNameCanBeAssigned() {
        TestUser user = newUser();
        TestUser other = newUser();
        Map<String, Object> before = account(user);
        Map<String, Object> otherBefore = account(other);

        ResponseEntity<JsonNode> response = patch(user, """
                {"displayName":"Mallory","role":"ADMIN","email":"mallory@example.com","username":"%s",
                 "id":1,"balance":"999999999","passwordHash":"x","password":"another-password",
                 "isActive":false,"active":false}""".formatted(other.username()));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("role").asText()).isEqualTo("USER");
        Map<String, Object> expected = new HashMap<>(before);
        expected.put("display_name", "Mallory");
        expected.remove("updated_at");
        Map<String, Object> after = account(user);
        after.remove("updated_at");
        assertThat(after).isEqualTo(expected);
        assertThat(account(other)).isEqualTo(otherBefore);
        assertThat(balance(user)).isZero();
        assertThat(get("/api/admin/dashboard", user.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void theProfileNeedsAToken() {
        assertThat(rest.getForEntity("/api/users/me", JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private ResponseEntity<JsonNode> rename(TestUser user, String name) {
        return send(user, Map.of("displayName", name));
    }

    private ResponseEntity<JsonNode> patch(TestUser user, String json) {
        return send(user, json);
    }

    private ResponseEntity<JsonNode> send(TestUser user, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(user.token());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange("/api/users/me", HttpMethod.PATCH, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private Map<String, Object> account(TestUser user) {
        return new HashMap<>(jdbc.queryForMap("SELECT * FROM users WHERE username = ?", user.username()));
    }
}
