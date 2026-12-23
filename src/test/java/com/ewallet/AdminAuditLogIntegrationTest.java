package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class AdminAuditLogIntegrationTest extends MoneyTestSupport {

    private static final String PATH = "/api/admin/audit-logs";
    private static final String REASON = "Owner reported the phone stolen";

    @Test
    void onlyAnAuthenticatedAdminCanRead() {
        TestUser user = newUser();

        assertError(rest.getForEntity(PATH, JsonNode.class), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertError(get(PATH, user.token()), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    @Test
    void anItemHasExactlyTheFieldsAnAdminNeedsAndNoEmail() {
        TestUser admin = newAdmin();
        TestUser user = newUser();
        lockUser(admin, user);

        JsonNode page = list(admin, "?userId=" + userId(user));

        assertThat(page.get("items")).isNotEmpty();
        // The full set, so that an email or another personal field cannot be added unnoticed
        for (JsonNode item : page.get("items")) {
            assertThat(item.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "action", "outcome",
                    "actorId", "actorUsername", "targetId", "targetUsername", "reason", "transactionReference",
                    "requestId", "createdAt");
        }
        assertThat(page.toString()).doesNotContain(email(user)).doesNotContain(email(admin));
    }

    @Test
    void aUserLockShowsTheAdminAsActorAndTheUserAsTarget() {
        TestUser admin = newAdmin();
        TestUser user = newUser();
        assertThat(lockUser(admin, user).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        // Already locked, so this one is refused
        assertError(lockUser(admin, user), HttpStatus.CONFLICT, "STATE_UNCHANGED");

        JsonNode items = list(admin, "?userId=" + userId(user) + "&action=USER_LOCK").get("items");

        assertThat(items).extracting(i -> i.get("outcome").asText()).containsExactly("FAILURE", "SUCCESS");
        for (JsonNode item : items) {
            assertThat(item.get("action").asText()).isEqualTo("USER_LOCK");
            assertThat(item.get("actorId").asLong()).isEqualTo(userId(admin));
            assertThat(item.get("actorUsername").asText()).isEqualTo(admin.username());
            assertThat(item.get("targetId").asLong()).isEqualTo(userId(user));
            assertThat(item.get("targetUsername").asText()).isEqualTo(user.username());
            assertThat(item.get("reason").asText()).isEqualTo(REASON);
            assertThat(item.get("transactionReference").isNull()).isTrue();
            assertThat(item.get("requestId").asText()).isNotBlank();
            assertThat(Instant.parse(item.get("createdAt").asText())).isBefore(Instant.now());
        }
    }

    @Test
    void userIdFindsWhatTheUserDidAndWhatWasDoneToThemNewestFirst() {
        TestUser admin = newAdmin();
        TestUser alice = newUser();
        TestUser bob = newUser();
        String reference = topUp(alice, newKey(), 1000).getBody().get("reference").asText();
        topUp(bob, newKey(), 500);
        lockUser(admin, alice);
        long aliceId = userId(alice);

        JsonNode items = list(admin, "?userId=" + aliceId).get("items");

        assertThat(items).extracting(i -> i.get("action").asText())
                .containsExactly("USER_LOCK", "TOP_UP", "LOGIN", "REGISTER");
        assertThat(items).extracting(i -> i.get("outcome").asText()).containsOnly("SUCCESS");
        assertThat(ids(items)).isSortedAccordingTo((a, b) -> Long.compare(b, a)).doesNotHaveDuplicates();
        for (JsonNode item : items) {
            assertThat(item.get("actorId").asLong() == aliceId || item.get("targetId").asLong() == aliceId)
                    .as(item.toString()).isTrue();
        }
        assertThat(items.get(1).get("transactionReference").asText()).isEqualTo(reference);
        assertThat(items.get(1).get("actorUsername").asText()).isEqualTo(alice.username());
        assertThat(items.get(0).get("actorId").asLong()).isEqualTo(userId(admin));
        assertThat(items.get(0).get("targetUsername").asText()).isEqualTo(alice.username());
        assertThat(items.toString()).doesNotContain(bob.username());
    }

    @Test
    void actionFiltersAloneWithUserIdAndTogether() {
        TestUser admin = newAdmin();
        TestUser user = newUser();
        String reference = topUp(user, newKey(), 1000).getBody().get("reference").asText();
        long id = userId(user);

        JsonNode topUps = list(admin, "?action=TOP_UP").get("items");
        assertThat(topUps).extracting(i -> i.get("action").asText()).containsOnly("TOP_UP");
        assertThat(topUps.findValuesAsText("transactionReference")).contains(reference);

        JsonNode both = list(admin, "?userId=" + id + "&action=TOP_UP");
        assertThat(both.get("items")).hasSize(1);
        assertThat(both.get("items").get(0).get("transactionReference").asText()).isEqualTo(reference);
        assertThat(both.get("totalItems").asLong()).isEqualTo(1);
        assertThat(list(admin, "?action=LOGIN&userId=" + id).get("items"))
                .extracting(i -> i.get("action").asText()).containsExactly("LOGIN");

        JsonNode never = list(admin, "?userId=" + id + "&action=TRANSFER");
        assertThat(never.get("items")).isEmpty();
        assertThat(never.get("totalItems").asLong()).isZero();
        assertThat(never.get("totalPages").asInt()).isZero();
    }

    @Test
    void aFailedLoginWithAnUnknownEmailNamesNoUser() {
        TestUser admin = newAdmin();
        String requestId = "audit-view-" + UUID.randomUUID();
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Request-Id", requestId);
        rest.exchange("/api/auth/login", HttpMethod.POST, new HttpEntity<>(Map.of("email",
                "nobody-" + UUID.randomUUID() + "@example.com", "password", "integration-test-pw"), headers),
                String.class);

        JsonNode item = null;
        for (JsonNode candidate : list(admin, "?action=LOGIN&size=50").get("items")) {
            if (candidate.get("requestId").asText().equals(requestId)) {
                item = candidate;
            }
        }

        assertThat(item).as("the failed login on the first page").isNotNull();
        assertThat(item.get("action").asText()).isEqualTo("LOGIN");
        assertThat(item.get("outcome").asText()).isEqualTo("FAILURE");
        for (String field : new String[] { "actorId", "actorUsername", "targetId", "targetUsername", "reason",
                "transactionReference" }) {
            assertThat(item.has(field)).as(field).isTrue();
            assertThat(item.get(field).isNull()).as(field).isTrue();
        }
    }

    @Test
    void pagesAreSlicesNewestFirst() {
        TestUser admin = newAdmin();
        TestUser user = newUser();
        List<String> references = new ArrayList<>();
        for (int amount = 1; amount <= 5; amount++) {
            references.add(topUp(user, newKey(), amount).getBody().get("reference").asText());
        }
        String filter = "?userId=" + userId(user) + "&action=TOP_UP";

        JsonNode second = list(admin, filter + "&page=1&size=2");

        assertThat(second.get("items").findValuesAsText("transactionReference"))
                .containsExactly(references.get(2), references.get(1));
        assertThat(second.get("page").asInt()).isEqualTo(1);
        assertThat(second.get("size").asInt()).isEqualTo(2);
        assertThat(second.get("totalItems").asLong()).isEqualTo(5);
        assertThat(second.get("totalPages").asInt()).isEqualTo(3);
        assertThat(list(admin, filter + "&page=2&size=2").get("items").findValuesAsText("transactionReference"))
                .containsExactly(references.get(0));
        JsonNode pastTheEnd = list(admin, filter + "&page=3&size=2");
        assertThat(pastTheEnd.get("items")).isEmpty();
        assertThat(pastTheEnd.get("totalItems").asLong()).isEqualTo(5);
        JsonNode defaults = list(admin, filter);
        assertThat(defaults.get("page").asInt()).isZero();
        assertThat(defaults.get("size").asInt()).isEqualTo(20);
        assertThat(defaults.get("items").findValuesAsText("transactionReference"))
                .containsExactlyElementsOf(references.reversed());
    }

    @Test
    void invalidParametersAreRejected() {
        TestUser admin = newAdmin();

        for (String query : new String[] { "?size=51", "?size=0", "?page=-1", "?page=2147483647" }) {
            assertError(get(PATH + query, admin.token()), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }
        assertError(get(PATH + "?action=NOT_AN_ACTION", admin.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");
        assertError(get(PATH + "?userId=abc", admin.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");

        JsonNode unknown = list(admin, "?userId=" + Long.MAX_VALUE);
        assertThat(unknown.get("items")).isEmpty();
        assertThat(unknown.get("totalItems").asLong()).isZero();
        assertThat(unknown.get("totalPages").asInt()).isZero();
    }

    @Test
    void readingTheLogAddsNoEventToIt() {
        TestUser admin = newAdmin();
        long adminId = userId(admin);
        int before = eventsOf(adminId);
        String requestId = "audit-read-" + UUID.randomUUID();

        for (String query : new String[] { "", "?userId=" + adminId, "?action=LOGIN", "?size=0" }) {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(admin.token());
            headers.set("X-Request-Id", requestId);
            rest.exchange(PATH + query, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
        }

        assertThat(eventsOf(adminId)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE request_id = ?", Integer.class,
                requestId)).isZero();
    }

    // No API creates admins, so the role is set through the owner connection
    private TestUser newAdmin() {
        TestUser admin = newUser();
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = ?", admin.username());
        return admin;
    }

    private ResponseEntity<JsonNode> lockUser(TestUser admin, TestUser user) {
        return post("/api/admin/users/" + userId(user) + "/lock", admin.token(), null,
                "{\"reason\":\"" + REASON + "\"}");
    }

    private JsonNode list(TestUser admin, String query) {
        ResponseEntity<JsonNode> response = get(PATH + query, admin.token());
        assertThat(response.getStatusCode()).as(String.valueOf(response.getBody())).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private static List<Long> ids(JsonNode items) {
        List<Long> ids = new ArrayList<>();
        items.forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private int eventsOf(long userId) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE actor_user_id = ? OR target_user_id = ?",
                Integer.class, userId, userId);
    }

    // As MoneyTestSupport registers them
    private static String email(TestUser user) {
        return user.username() + "@example.com";
    }

    private long userId(TestUser user) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, user.username());
    }
}
