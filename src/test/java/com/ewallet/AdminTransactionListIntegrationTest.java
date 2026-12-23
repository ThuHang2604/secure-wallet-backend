package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class AdminTransactionListIntegrationTest extends MoneyTestSupport {

    private static final String PATH = "/api/admin/transactions";

    @Test
    void onlyAnAuthenticatedAdminCanList() {
        TestUser user = newUser();

        assertError(rest.getForEntity(PATH, JsonNode.class), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertError(get(PATH, user.token()), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    @Test
    void anItemHasExactlyTheFieldsAnAdminNeedsAndNoNote() {
        TestUser admin = newAdmin();
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 1000);
        String note = "Private note " + newKey();
        JsonNode sent = post("/api/transfers", alice.token(), newKey(), "{\"fromWalletId\":\"" + alice.walletId()
                + "\",\"toUsername\":\"" + bob.username() + "\",\"amount\":\"300\",\"note\":\"" + note + "\"}")
                .getBody();

        JsonNode page = list(admin, "?reference=" + sent.get("reference").asText());

        assertThat(page.get("items")).hasSize(1);
        JsonNode item = page.get("items").get(0);
        // The full set, so that a note, a balance or an internal id cannot be added unnoticed
        assertThat(item.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "reference", "type", "status",
                "amount", "senderId", "senderUsername", "recipientId", "recipientUsername", "createdAt");
        assertThat(page.toString()).doesNotContain(note);
        assertThat(item.get("id").asText()).isEqualTo(sent.get("transactionId").asText());
        assertThat(item.get("reference").asText()).isEqualTo(sent.get("reference").asText());
        assertThat(item.get("type").asText()).isEqualTo("TRANSFER");
        assertThat(item.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(Instant.parse(item.get("createdAt").asText())).isBefore(Instant.now());
    }

    @Test
    void aTransferShowsBothSidesAndATopUpOnlyItsOwner() {
        TestUser admin = newAdmin();
        TestUser alice = newUser();
        TestUser bob = newUser();
        String topUpReference = topUp(alice, newKey(), 1000).getBody().get("reference").asText();
        String transferReference = transfer(alice, bob.username(), newKey(), 300).getBody().get("reference")
                .asText();

        JsonNode transfer = list(admin, "?reference=" + transferReference).get("items").get(0);
        assertThat(transfer.get("amount").asText()).isEqualTo("300");
        assertThat(transfer.get("senderId").asLong()).isEqualTo(userId(alice));
        assertThat(transfer.get("senderUsername").asText()).isEqualTo(alice.username());
        assertThat(transfer.get("recipientId").asLong()).isEqualTo(userId(bob));
        assertThat(transfer.get("recipientUsername").asText()).isEqualTo(bob.username());

        JsonNode topUp = list(admin, "?reference=" + topUpReference).get("items").get(0);
        assertThat(topUp.get("type").asText()).isEqualTo("TOP_UP");
        assertThat(topUp.get("amount").asText()).isEqualTo("1000");
        assertThat(topUp.has("senderId")).isTrue();
        assertThat(topUp.get("senderId").isNull()).isTrue();
        assertThat(topUp.has("senderUsername")).isTrue();
        assertThat(topUp.get("senderUsername").isNull()).isTrue();
        assertThat(topUp.get("recipientId").asLong()).isEqualTo(userId(alice));
        assertThat(topUp.get("recipientUsername").asText()).isEqualTo(alice.username());
    }

    @Test
    void userIdFindsMoneySentReceivedAndToppedUpNewestFirst() {
        TestUser admin = newAdmin();
        TestUser alice = newUser();
        TestUser bob = newUser();
        TestUser carol = newUser();
        String aliceTopUp = topUp(alice, newKey(), 1000).getBody().get("reference").asText();
        String bobTopUp = topUp(bob, newKey(), 500).getBody().get("reference").asText();
        String aliceToBob = transfer(alice, bob.username(), newKey(), 300).getBody().get("reference").asText();
        String bobToAlice = transfer(bob, alice.username(), newKey(), 50).getBody().get("reference").asText();
        String bobToCarol = transfer(bob, carol.username(), newKey(), 20).getBody().get("reference").asText();

        assertThat(references(admin, "?userId=" + userId(alice)))
                .containsExactly(bobToAlice, aliceToBob, aliceTopUp);
        assertThat(references(admin, "?userId=" + userId(bob)))
                .containsExactly(bobToCarol, bobToAlice, aliceToBob, bobTopUp);
        assertThat(references(admin, "?userId=" + userId(carol))).containsExactly(bobToCarol);
    }

    @Test
    void referenceFindsExactlyOneIgnoringCaseAndSpaces() {
        TestUser admin = newAdmin();
        TestUser alice = newUser();
        TestUser bob = newUser();
        TestUser carol = newUser();
        topUp(alice, newKey(), 1000);
        String reference = transfer(alice, bob.username(), newKey(), 300).getBody().get("reference").asText();

        assertThat(references(admin, "?reference=" + reference)).containsExactly(reference);
        // Raw characters: the client encodes them once, as a browser would
        assertThat(references(admin, "?reference=  " + reference.toLowerCase(Locale.ROOT) + " "))
                .containsExactly(reference);
        assertThat(references(admin, "?reference=" + reference.substring(0, reference.length() - 1))).isEmpty();
        assertThat(references(admin, "?reference=" + reference.substring(2))).isEmpty();
        assertThat(references(admin, "?reference=" + reference + "&userId=" + userId(bob)))
                .containsExactly(reference);
        assertThat(references(admin, "?reference=" + reference + "&userId=" + userId(carol))).isEmpty();
    }

    @Test
    void unknownReferenceOrUserIdIsAnEmptyPage() {
        TestUser admin = newAdmin();

        for (String query : new String[] { "?reference=TX0000000000000000", "?userId=" + Long.MAX_VALUE }) {
            JsonNode page = list(admin, query);
            assertThat(page.get("items")).isEmpty();
            assertThat(page.get("totalItems").asLong()).isZero();
            assertThat(page.get("totalPages").asInt()).isZero();
        }
    }

    @Test
    void pagesAreSlicesNewestFirst() {
        TestUser admin = newAdmin();
        TestUser user = newUser();
        for (int amount = 1; amount <= 5; amount++) {
            topUp(user, newKey(), amount);
        }
        String filter = "?userId=" + userId(user);

        JsonNode second = list(admin, filter + "&page=1&size=2");

        assertThat(second.get("items")).extracting(i -> i.get("amount").asText()).containsExactly("3", "2");
        assertThat(second.get("page").asInt()).isEqualTo(1);
        assertThat(second.get("size").asInt()).isEqualTo(2);
        assertThat(second.get("totalItems").asLong()).isEqualTo(5);
        assertThat(second.get("totalPages").asInt()).isEqualTo(3);
        assertThat(list(admin, filter + "&page=2&size=2").get("items"))
                .extracting(i -> i.get("amount").asText()).containsExactly("1");
        JsonNode pastTheEnd = list(admin, filter + "&page=3&size=2");
        assertThat(pastTheEnd.get("items")).isEmpty();
        assertThat(pastTheEnd.get("totalItems").asLong()).isEqualTo(5);
        JsonNode defaults = list(admin, filter);
        assertThat(defaults.get("page").asInt()).isZero();
        assertThat(defaults.get("size").asInt()).isEqualTo(20);
        assertThat(defaults.get("items")).hasSize(5);
    }

    @Test
    void invalidParametersAreRejected() {
        TestUser admin = newAdmin();

        for (String query : new String[] { "?size=51", "?size=0", "?page=-1", "?page=2147483647",
                "?reference=" + "X".repeat(33), "?reference=a\u0000b", "?reference=a\nb" }) {
            assertError(get(PATH + query, admin.token()), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }
        assertError(get(PATH + "?userId=abc", admin.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");
        assertError(get(PATH + "?size=ten", admin.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");
        assertThat(get(PATH + "?reference=" + "X".repeat(32), admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void anAdminStillCannotOpenSomeoneElsesTransactionInTheUserApi() {
        TestUser admin = newAdmin();
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 1000);
        String id = transfer(alice, bob.username(), newKey(), 300).getBody().get("transactionId").asText();

        assertError(get("/api/transactions/" + id, admin.token()), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    // No API creates admins, so the role is set through the owner connection
    private TestUser newAdmin() {
        TestUser admin = newUser();
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = ?", admin.username());
        return admin;
    }

    private JsonNode list(TestUser admin, String query) {
        ResponseEntity<JsonNode> response = get(PATH + query, admin.token());
        assertThat(response.getStatusCode()).as(String.valueOf(response.getBody())).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private List<String> references(TestUser admin, String query) {
        return list(admin, query).get("items").findValuesAsText("reference");
    }

    private long userId(TestUser user) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, user.username());
    }
}
