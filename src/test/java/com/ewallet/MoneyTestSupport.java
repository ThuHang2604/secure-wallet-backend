package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

import com.fasterxml.jackson.databind.JsonNode;

/** Users, requests and ledger checks shared by the tests that move money. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
abstract class MoneyTestSupport {

    private static final String PASSWORD = "integration-test-pw";

    @Autowired
    protected TestRestTemplate rest;

    /** Connected as the database owner, to set up and inspect what the application may not. */
    protected JdbcTemplate jdbc;

    @Autowired
    void connectAsOwner(PostgreSQLContainer<?> postgres) {
        jdbc = TestcontainersConfig.ownerJdbc(postgres);
    }

    protected record TestUser(String username, String token, String walletId) {
    }

    private final List<TestUser> users = new ArrayList<>();

    // Whatever a test did, every wallet it used must still agree with its ledger
    @AfterEach
    void everyWalletMatchesItsLedger() {
        users.forEach(user -> assertBalanceMatchesLedger(user, balance(user)));
    }

    // Test classes share one database, so names must not repeat
    protected TestUser newUser() {
        String username = "m" + UUID.randomUUID().toString().substring(0, 12);
        String email = username + "@example.com";
        rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", PASSWORD), String.class);
        String token = rest.postForObject("/api/auth/login", Map.of("email", email, "password", PASSWORD),
                JsonNode.class).get("token").asText();
        String walletId = rest.exchange("/api/wallets", HttpMethod.GET, new HttpEntity<>(auth(token)), JsonNode.class)
                .getBody().get(0).get("id").asText();
        TestUser user = new TestUser(username, token, walletId);
        users.add(user);
        return user;
    }

    protected ResponseEntity<JsonNode> post(String path, String token, String idempotencyKey, String json) {
        HttpHeaders headers = auth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(json, headers), JsonNode.class);
    }

    protected ResponseEntity<JsonNode> get(String path, String token) {
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(auth(token)), JsonNode.class);
    }

    protected ResponseEntity<JsonNode> topUp(TestUser user, String key, long amount) {
        return post("/api/wallets/" + user.walletId() + "/top-ups", user.token(), key,
                "{\"amount\":\"" + amount + "\"}");
    }

    protected ResponseEntity<JsonNode> transfer(TestUser from, String toUsername, String key, long amount) {
        return post("/api/transfers", from.token(), key, "{\"fromWalletId\":\"" + from.walletId()
                + "\",\"toUsername\":\"" + toUsername + "\",\"amount\":\"" + amount + "\"}");
    }

    protected void assertError(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).as(String.valueOf(response.getBody())).isEqualTo(status);
        assertThat(response.getBody().get("code").asText()).isEqualTo(code);
    }

    protected static String newKey() {
        return UUID.randomUUID().toString();
    }

    /** Runs the requests at the same moment and returns their responses. */
    protected <T> List<T> concurrently(int count, IntFunction<T> request) {
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    return request.apply(index);
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    protected void lockWallet(TestUser user) {
        jdbc.update("UPDATE wallets SET status = 'LOCKED' WHERE public_id = ?::uuid", user.walletId());
    }

    protected long balance(TestUser user) {
        return jdbc.queryForObject("SELECT balance FROM wallets WHERE public_id = ?::uuid", Long.class,
                user.walletId());
    }

    protected int entryCount(TestUser user) {
        return jdbc.queryForObject("SELECT count(*) FROM ledger_entries e JOIN wallets w ON w.id = e.wallet_id "
                + "WHERE w.public_id = ?::uuid", Integer.class, user.walletId());
    }

    protected int transferCount(TestUser sender) {
        return jdbc.queryForObject("SELECT count(*) FROM transactions t JOIN users u ON u.id = t.initiator_user_id "
                + "WHERE u.username = ? AND t.type = 'TRANSFER'", Integer.class, sender.username());
    }

    /** The balance must be exactly what the ledger adds up to. */
    protected void assertBalanceMatchesLedger(TestUser user, long expected) {
        Long ledger = jdbc.queryForObject("SELECT coalesce(sum(CASE e.direction WHEN 'CREDIT' THEN e.amount "
                + "ELSE -e.amount END), 0) FROM ledger_entries e JOIN wallets w ON w.id = e.wallet_id "
                + "WHERE w.public_id = ?::uuid", Long.class, user.walletId());
        assertThat(balance(user)).isEqualTo(expected);
        assertThat(ledger).isEqualTo(expected);
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
