package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class AdminUserListIntegrationTest extends MoneyTestSupport {

    private static final String PASSWORD = "integration-test-pw";
    private static final String REASON = "{\"reason\":\"Owner reported the phone stolen\"}";

    @Test
    void onlyAnAuthenticatedAdminCanList() {
        TestUser user = newUser();

        assertError(rest.getForEntity("/api/admin/users", JsonNode.class), HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED");
        assertError(get("/api/admin/users", user.token()), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    @Test
    void anItemHasExactlyTheFieldsAnAdminNeeds() {
        TestUser admin = newAdmin();
        String tag = newTag();
        register(tag + "Item", tag + "item@example.com");
        jdbc.update("UPDATE users SET display_name = 'Minh' WHERE username = ?", tag + "Item");

        JsonNode items = list(admin, "?query=" + tag).get("items");

        assertThat(items).hasSize(1);
        JsonNode item = items.get(0);
        // The full set, so that a balance or a password hash cannot be added unnoticed
        assertThat(item.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "username", "email",
                "displayName", "role", "active", "createdAt", "walletId", "walletStatus");
        assertThat(item.get("id").asLong()).isEqualTo(userId(tag + "Item"));
        assertThat(item.get("username").asText()).isEqualTo(tag + "Item");
        assertThat(item.get("email").asText()).isEqualTo(tag + "item@example.com");
        assertThat(item.get("displayName").asText()).isEqualTo("Minh");
        assertThat(item.get("role").asText()).isEqualTo("USER");
        assertThat(item.get("active").asBoolean()).isTrue();
        assertThat(Instant.parse(item.get("createdAt").asText())).isBefore(Instant.now());
        assertThat(item.get("walletId").asText()).isEqualTo(jdbc.queryForObject(
                "SELECT w.public_id::text FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.username = ?",
                String.class, tag + "Item"));
        assertThat(item.get("walletStatus").asText()).isEqualTo("ACTIVE");
    }

    @Test
    void searchesPartOfTheUsernameOrTheEmailIgnoringCase() {
        TestUser admin = newAdmin();
        String tag = newTag();
        register(tag + "Alpha", tag + "first@example.com");
        register(tag + "beta", tag + "second.mail@example.com");

        assertThat(usernames(admin, "  " + (tag + "alp").toUpperCase() + "  ")).containsExactly(tag + "Alpha");
        // Only the email contains this part
        assertThat(usernames(admin, " " + tag + "Second.MAIL@Example ")).containsExactly(tag + "beta");
        assertThat(usernames(admin, tag)).containsExactly(tag + "beta", tag + "Alpha");
    }

    @Test
    void underscoreAndPercentMatchOnlyThemselves() {
        TestUser admin = newAdmin();
        String tag = newTag();
        register(tag + "a_b", tag + "one@example.com");
        register(tag + "acb", tag + "two@example.com");
        register(tag + "p1", tag + "p%q@example.com");
        register(tag + "p2", tag + "pzzq@example.com");

        // Raw characters: the client encodes them once, as a browser would
        assertThat(usernames(admin, tag + "a_b")).containsExactly(tag + "a_b");
        assertThat(usernames(admin, tag + "p%q")).containsExactly(tag + "p1");
        // As wildcards these would match all four
        for (String query : new String[] { tag + "%", tag + "_" }) {
            ResponseEntity<JsonNode> response = get("/api/admin/users?query=" + query, admin.token());
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().get("items")).isEmpty();
            assertThat(response.getBody().get("totalItems").asLong()).isZero();
            assertThat(response.getBody().get("totalPages").asInt()).isZero();
        }
    }

    @Test
    void pagesAreSlicesHighestIdFirst() {
        TestUser admin = newAdmin();
        String tag = newTag();
        for (int i = 1; i <= 5; i++) {
            register(tag + "u" + i, tag + "u" + i + "@example.com");
        }

        JsonNode second = list(admin, "?query=" + tag + "&page=1&size=2");

        assertThat(second.get("items")).extracting(i -> i.get("username").asText())
                .containsExactly(tag + "u3", tag + "u2");
        assertThat(second.get("page").asInt()).isEqualTo(1);
        assertThat(second.get("size").asInt()).isEqualTo(2);
        assertThat(second.get("totalItems").asLong()).isEqualTo(5);
        assertThat(second.get("totalPages").asInt()).isEqualTo(3);
        assertThat(list(admin, "?query=" + tag + "&page=2&size=2").get("items"))
                .extracting(i -> i.get("username").asText()).containsExactly(tag + "u1");
        JsonNode pastTheEnd = list(admin, "?query=" + tag + "&page=3&size=2");
        assertThat(pastTheEnd.get("items")).isEmpty();
        assertThat(pastTheEnd.get("totalItems").asLong()).isEqualTo(5);
        JsonNode defaults = list(admin, "?query=" + tag);
        assertThat(defaults.get("page").asInt()).isZero();
        assertThat(defaults.get("size").asInt()).isEqualTo(20);
        assertThat(defaults.get("items")).hasSize(5);
    }

    @Test
    void invalidParametersAreRejected() {
        TestUser admin = newAdmin();

        for (String query : new String[] { "?size=51", "?size=0", "?page=-1", "?page=2147483647",
                "?query=" + "x".repeat(255), "?query=a\u0000b", "?query=a\nb" }) {
            assertError(get("/api/admin/users" + query, admin.token()), HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR");
        }
        assertError(get("/api/admin/users?size=ten", admin.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");
        assertThat(get("/api/admin/users?query=" + "x".repeat(254), admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void theListShowsLocksMadeWithItsIds() {
        TestUser admin = newAdmin();
        String tag = newTag();
        register(tag + "target", tag + "target@example.com");
        JsonNode before = list(admin, "?query=" + tag).get("items").get(0);

        assertThat(post("/api/admin/users/" + before.get("id").asLong() + "/lock", admin.token(), null, REASON)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(post("/api/admin/wallets/" + before.get("walletId").asText() + "/lock", admin.token(), null,
                REASON).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode after = list(admin, "?query=" + tag).get("items").get(0);
        assertThat(after.get("active").asBoolean()).isFalse();
        assertThat(after.get("walletStatus").asText()).isEqualTo("LOCKED");
    }

    @Test
    void anAccountWithoutAWalletIsListed() {
        TestUser admin = newAdmin();
        String tag = newTag();
        // Registration always opens a wallet, so this account can only be made directly in the database
        jdbc.update("INSERT INTO users (username, email, password_hash, is_active, role, created_at, updated_at) "
                + "VALUES (?, ?, 'not-a-hash', true, 'USER', now(), now())", tag + "nowallet",
                tag + "nowallet@example.com");

        JsonNode items = list(admin, "?query=" + tag).get("items");

        assertThat(items).hasSize(1);
        assertThat(items.get(0).get("username").asText()).isEqualTo(tag + "nowallet");
        assertThat(items.get(0).has("walletId")).isTrue();
        assertThat(items.get(0).get("walletId").isNull()).isTrue();
        assertThat(items.get(0).has("walletStatus")).isTrue();
        assertThat(items.get(0).get("walletStatus").isNull()).isTrue();
    }

    // Test classes share one database. Other classes' usernames are "m" and hex digits, which never
    // contain "ul", so filtering by this tag sees only the users this test made
    private static String newTag() {
        return "ul" + UUID.randomUUID().toString().substring(0, 8);
    }

    // No API creates admins, so the role is set through the owner connection
    private TestUser newAdmin() {
        TestUser admin = newUser();
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = ?", admin.username());
        return admin;
    }

    private void register(String username, String email) {
        ResponseEntity<String> response = rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", PASSWORD), String.class);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
    }

    private JsonNode list(TestUser admin, String query) {
        ResponseEntity<JsonNode> response = get("/api/admin/users" + query, admin.token());
        assertThat(response.getStatusCode()).as(String.valueOf(response.getBody())).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private List<String> usernames(TestUser admin, String query) {
        return list(admin, "?query=" + query).get("items").findValuesAsText("username");
    }

    private long userId(String username) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, username);
    }
}
