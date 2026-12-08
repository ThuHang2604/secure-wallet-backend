package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;

import com.fasterxml.jackson.databind.JsonNode;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class WalletApiIntegrationTest {

    private static final String PASSWORD = "integration-test-pw";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private PostgreSQLContainer<?> postgres;

    @Test
    void newUserSeesExactlyOneEmptyWallet() {
        String token = registerAndLogin("uma");

        var list = get("/api/wallets", token);

        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody()).hasSize(1);
        JsonNode wallet = list.getBody().get(0);
        assertThat(wallet.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "currency", "balance", "status");
        assertThat(wallet.get("currency").asText()).isEqualTo("VND");
        assertThat(wallet.get("balance").isTextual()).isTrue();
        assertThat(wallet.get("balance").asText()).isEqualTo("0");
        assertThat(wallet.get("status").asText()).isEqualTo("ACTIVE");
        UUID.fromString(wallet.get("id").asText());

        var one = get("/api/wallets/" + wallet.get("id").asText(), token);

        assertThat(one.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(one.getBody()).isEqualTo(wallet);
    }

    @Test
    void balanceIsAWholeNumberInPlainDigits() {
        String token = registerAndLogin("vera");
        // No API changes balances yet. The largest whole amount the column holds
        TestcontainersConfig.ownerJdbc(postgres).update("UPDATE wallets SET balance = 99999999999999999, status = 'LOCKED' "
                + "WHERE user_id = (SELECT id FROM users WHERE username = 'vera')");

        JsonNode wallet = get("/api/wallets", token).getBody().get(0);

        assertThat(wallet.get("balance").asText()).isEqualTo("99999999999999999");
        assertThat(wallet.get("status").asText()).isEqualTo("LOCKED");
    }

    @Test
    void anotherUsersWalletLooksExactlyLikeAMissingOne() {
        String alice = registerAndLogin("walt");
        String bobsWallet = walletId(registerAndLogin("xena"));

        var others = get("/api/wallets/" + bobsWallet, alice);
        var missing = get("/api/wallets/" + UUID.randomUUID(), alice);

        for (var response : new ResponseEntity[] { others, missing }) {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            JsonNode body = (JsonNode) response.getBody();
            assertThat(body.get("code").asText()).isEqualTo("NOT_FOUND");
            assertThat(body.get("message").asText()).isEqualTo("Wallet not found");
        }
        assertThat(get("/api/wallets", alice).getBody()).hasSize(1);
        assertThat(walletId(alice)).isNotEqualTo(bobsWallet);
    }

    @Test
    void walletsNeedAToken() {
        String id = walletId(registerAndLogin("yuri"));

        for (String path : new String[] { "/api/wallets", "/api/wallets/" + id }) {
            var response = rest.getForEntity(path, JsonNode.class);
            assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(response.getBody().get("code").asText()).as(path).isEqualTo("UNAUTHENTICATED");
        }
    }

    @Test
    void anIdThatIsNotAUuidIsABadRequest() {
        String token = registerAndLogin("zane");

        // "1" is what an internal id would look like
        for (String id : new String[] { "not-a-uuid", "1" }) {
            var response = get("/api/wallets/" + id, token);
            assertThat(response.getStatusCode()).as(id).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody().get("code").asText()).as(id).isEqualTo("BAD_REQUEST");
        }
    }

    private String registerAndLogin(String username) {
        String email = username + "@example.com";
        rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", PASSWORD), String.class);
        return rest.postForObject("/api/auth/login", Map.of("email", email, "password", PASSWORD), JsonNode.class)
                .get("token").asText();
    }

    private String walletId(String token) {
        return get("/api/wallets", token).getBody().get(0).get("id").asText();
    }

    private ResponseEntity<JsonNode> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }
}
