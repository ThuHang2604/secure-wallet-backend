package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class TransactionHistoryIntegrationTest extends MoneyTestSupport {

    @Test
    void listsTopUpsSentAndReceivedNewestFirst() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 1000);
        topUp(bob, newKey(), 500);
        post("/api/transfers", alice.token(), newKey(), "{\"fromWalletId\":\"" + alice.walletId()
                + "\",\"toUsername\":\"" + bob.username() + "\",\"amount\":\"300\",\"note\":\"Lunch\"}");
        transfer(bob, alice.username(), newKey(), 50);

        JsonNode items = history(alice, "").get("items");

        assertThat(items).hasSize(3);
        assertItem(items.get(0), "TRANSFER", "IN", "50", bob.username(), null, "750");
        assertItem(items.get(1), "TRANSFER", "OUT", "300", bob.username(), "Lunch", "700");
        assertItem(items.get(2), "TOP_UP", "IN", "1000", null, null, "1000");
    }

    @Test
    void bothSidesOfATransferSeeItFromTheirOwnWallet() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 1000);
        String id = transfer(alice, bob.username(), newKey(), 300).getBody().get("transactionId").asText();

        assertItem(item(alice, id).getBody(), "TRANSFER", "OUT", "300", bob.username(), null, "700");
        assertItem(item(bob, id).getBody(), "TRANSFER", "IN", "300", alice.username(), null, "300");
    }

    @Test
    void aUserCannotSeeAnotherUsersTransactions() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        TestUser carol = newUser();
        topUp(alice, newKey(), 100);
        String bobTopUp = topUp(bob, newKey(), 1000).getBody().get("transactionId").asText();
        String bobToCarol = transfer(bob, carol.username(), newKey(), 200).getBody().get("transactionId").asText();

        assertThat(history(alice, "").get("items")).extracting(i -> i.get("id").asText())
                .hasSize(1)
                .doesNotContain(bobTopUp, bobToCarol);
        assertError(item(alice, bobTopUp), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertError(item(alice, bobToCarol), HttpStatus.NOT_FOUND, "NOT_FOUND");
        // Indistinguishable from a transaction that does not exist
        assertThat(item(alice, bobTopUp).getBody().get("message"))
                .isEqualTo(item(alice, UUID.randomUUID().toString()).getBody().get("message"));
        // Carol received from Bob, but Bob's top-up is not hers to see
        assertError(item(carol, bobTopUp), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void pagesAreSlicesOfTheWholeList() {
        TestUser user = newUser();
        for (int amount = 1; amount <= 5; amount++) {
            topUp(user, newKey(), amount);
        }

        JsonNode second = history(user, "?page=1&size=2");

        assertThat(second.get("items")).extracting(i -> i.get("amount").asText()).containsExactly("3", "2");
        assertThat(second.get("page").asInt()).isEqualTo(1);
        assertThat(second.get("size").asInt()).isEqualTo(2);
        assertThat(second.get("totalItems").asLong()).isEqualTo(5);
        assertThat(second.get("totalPages").asInt()).isEqualTo(3);
        assertThat(history(user, "?page=3&size=2").get("items")).isEmpty();
        assertThat(history(user, "").get("size").asInt()).isEqualTo(20);
        assertThat(history(user, "?size=50").get("items")).hasSize(5);
    }

    @Test
    void filtersByType() {
        TestUser alice = newUser();
        TestUser bob = newUser();
        topUp(alice, newKey(), 1000);
        transfer(alice, bob.username(), newKey(), 300);

        JsonNode transfers = history(alice, "?type=TRANSFER");

        assertThat(transfers.get("items")).extracting(i -> i.get("type").asText()).containsExactly("TRANSFER");
        assertThat(transfers.get("totalItems").asLong()).isEqualTo(1);
        assertThat(history(alice, "?type=TOP_UP").get("items")).extracting(i -> i.get("type").asText())
                .containsExactly("TOP_UP");
        assertThat(history(bob, "?type=TOP_UP").get("items")).isEmpty();
    }

    @Test
    void refusesBadParameters() {
        TestUser user = newUser();

        for (String query : new String[] { "?size=51", "?size=0", "?page=-1", "?page=2147483647" }) {
            assertError(get("/api/transactions" + query, user.token()), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }
        assertError(get("/api/transactions?type=REFUND", user.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");
        assertError(get("/api/transactions?size=ten", user.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");
        assertError(get("/api/transactions/not-a-uuid", user.token()), HttpStatus.BAD_REQUEST, "BAD_REQUEST");
    }

    @Test
    void needsAToken() {
        assertThat(rest.getForEntity("/api/transactions", JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(rest.getForEntity("/api/transactions/" + UUID.randomUUID(), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private JsonNode history(TestUser user, String query) {
        ResponseEntity<JsonNode> response = get("/api/transactions" + query, user.token());
        assertThat(response.getStatusCode()).as(String.valueOf(response.getBody())).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private ResponseEntity<JsonNode> item(TestUser user, String id) {
        return get("/api/transactions/" + id, user.token());
    }

    private void assertItem(JsonNode item, String type, String direction, String amount, String counterparty,
            String note, String balanceAfter) {
        assertThat(item.get("type").asText()).isEqualTo(type);
        assertThat(item.get("direction").asText()).isEqualTo(direction);
        assertThat(item.get("amount").asText()).isEqualTo(amount);
        assertThat(item.get("counterpartyUsername").textValue()).isEqualTo(counterparty);
        assertThat(item.get("note").textValue()).isEqualTo(note);
        assertThat(item.get("balanceAfter").asText()).isEqualTo(balanceAfter);
        assertThat(item.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(item.get("reference").asText()).startsWith("TX");
        assertThat(Instant.parse(item.get("createdAt").asText())).isBeforeOrEqualTo(Instant.now());
    }
}
