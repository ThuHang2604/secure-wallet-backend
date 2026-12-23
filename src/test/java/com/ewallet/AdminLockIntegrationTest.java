package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

class AdminLockIntegrationTest extends MoneyTestSupport {

    private static final String PASSWORD = "integration-test-pw";
    private static final String REASON = "{\"reason\":\"Owner reported the phone stolen\"}";

    @Test
    void onlyAnAuthenticatedAdminCanLockOrUnlock() {
        TestUser user = newUser();
        TestUser target = newUser();
        String path = "/api/admin/users/" + userId(target) + "/lock";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        assertError(rest.exchange(path, HttpMethod.POST, new HttpEntity<>(REASON, headers), JsonNode.class),
                HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertError(post(path, user.token(), null, REASON), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertError(post("/api/admin/users/" + userId(target) + "/unlock", user.token(), null, REASON),
                HttpStatus.FORBIDDEN, "ACCESS_DENIED");

        assertThat(isActive(target)).isTrue();
        assertThat(adminEvents(userId(user))).isEmpty();
    }

    @Test
    void lockingEndsEverySessionAndUnlockingRestoresNone() {
        TestUser admin = newAdmin();
        TestUser target = newUser();
        TestUser bystander = newUser();
        String targetCookie = refreshCookieOf(login(target));
        String bystanderCookie = refreshCookieOf(login(bystander));

        assertThat(lockUser(admin, target, REASON).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertError(login(target), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        assertError(get("/api/wallets", target.token()), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertError(refresh(targetCookie), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        // Another user's sessions are untouched
        assertThat(get("/api/wallets", bystander.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refresh(bystanderCookie).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(unlockUser(admin, target, REASON).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertError(refresh(targetCookie), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertError(get("/api/wallets", target.token()), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertThat(login(target).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void successesAreAuditedWithActorTargetAndReason() {
        TestUser admin = newAdmin();
        TestUser target = newUser();

        lockUser(admin, target, "{\"reason\":\"  Suspected account takeover  \"}");
        unlockUser(admin, target, "{\"reason\":\"Owner confirmed identity\"}");

        long id = userId(target);
        assertThat(adminEvents(userId(admin))).containsExactly(
                "USER_LOCK|SUCCESS|" + id + "|Suspected account takeover",
                "USER_UNLOCK|SUCCESS|" + id + "|Owner confirmed identity");
    }

    @Test
    void refusalsAreErrorsAndAudited() {
        TestUser admin = newAdmin();
        TestUser otherAdmin = newAdmin();
        TestUser target = newUser();
        long adminId = userId(admin);

        assertError(lockUser(admin, admin, REASON), HttpStatus.UNPROCESSABLE_ENTITY, "ADMIN_TARGET");
        assertError(lockUser(admin, otherAdmin, REASON), HttpStatus.UNPROCESSABLE_ENTITY, "ADMIN_TARGET");
        lockUser(admin, target, REASON);
        assertError(lockUser(admin, target, REASON), HttpStatus.CONFLICT, "STATE_UNCHANGED");
        assertError(post("/api/admin/users/999999999/lock", admin.token(), null, REASON), HttpStatus.NOT_FOUND,
                "NOT_FOUND");

        String reason = "Owner reported the phone stolen";
        assertThat(adminEvents(adminId)).containsExactly(
                "USER_LOCK|FAILURE|" + adminId + "|" + reason,
                "USER_LOCK|FAILURE|" + userId(otherAdmin) + "|" + reason,
                "USER_LOCK|SUCCESS|" + userId(target) + "|" + reason,
                "USER_LOCK|FAILURE|" + userId(target) + "|" + reason,
                "USER_LOCK|FAILURE|null|" + reason);
        assertThat(isActive(admin)).isTrue();
        assertThat(isActive(otherAdmin)).isTrue();
    }

    @Test
    void anInvalidReasonIsAValidationErrorAndNotAudited() {
        TestUser admin = newAdmin();
        TestUser target = newUser();

        for (String body : new String[] { "{}", "{\"reason\":\"   \"}",
                "{\"reason\":\"" + "x".repeat(201) + "\"}", "{\"reason\":\"first line\\nsecond line\"}" }) {
            assertError(lockUser(admin, target, body), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        }

        assertThat(isActive(target)).isTrue();
        assertThat(adminEvents(userId(admin))).isEmpty();
    }

    @Test
    void extraFieldsInTheBodyChangeNothing() {
        TestUser admin = newAdmin();
        TestUser target = newUser();

        lockUser(admin, target, "{\"reason\":\"Fraud report\",\"role\":\"ADMIN\",\"isActive\":true}");

        assertThat(isActive(target)).isFalse();
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, userId(target)))
                .isEqualTo("USER");
    }

    @Test
    void ofTwoSimultaneousLocksOneSucceeds() {
        TestUser admin = newAdmin();
        TestUser target = newUser();

        List<ResponseEntity<JsonNode>> responses = concurrently(2, i -> lockUser(admin, target, REASON));

        assertThat(responses).extracting(ResponseEntity::getStatusCode)
                .containsExactlyInAnyOrder(HttpStatus.NO_CONTENT, HttpStatus.CONFLICT);
        assertThat(responses).filteredOn(r -> r.getStatusCode() == HttpStatus.CONFLICT)
                .allSatisfy(r -> assertThat(r.getBody().get("code").asText()).isEqualTo("STATE_UNCHANGED"));
        assertThat(adminEvents(userId(admin))).filteredOn(e -> e.contains("|SUCCESS|")).hasSize(1);
    }

    @Test
    void nothingIsLockedIfTheAuditRecordCannotBeWritten() {
        TestUser admin = newAdmin();
        TestUser target = newUser();
        String cookie = refreshCookieOf(login(target));
        // Refuses only this admin's success records, so the shared database is otherwise unaffected
        jdbc.execute("CREATE OR REPLACE FUNCTION test_fail_admin_audit() RETURNS trigger LANGUAGE plpgsql AS "
                + "$$ BEGIN RAISE EXCEPTION 'injected failure'; END $$");
        jdbc.execute("CREATE TRIGGER test_fail_admin_audit BEFORE INSERT ON audit_events FOR EACH ROW "
                + "WHEN (NEW.actor_user_id = " + userId(admin) + " AND NEW.outcome = 'SUCCESS') "
                + "EXECUTE FUNCTION test_fail_admin_audit()");
        try {
            assertError(lockUser(admin, target, REASON), HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
        } finally {
            jdbc.execute("DROP TRIGGER test_fail_admin_audit ON audit_events");
        }

        assertThat(isActive(target)).isTrue();
        assertThat(refresh(cookie).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminEvents(userId(admin))).containsExactly(
                "USER_LOCK|FAILURE|" + userId(target) + "|Owner reported the phone stolen");
    }

    @Test
    void aLockedWalletMovesNoMoneyButItsOwnerCanStillUseTheAccount() {
        TestUser admin = newAdmin();
        TestUser owner = newUser();
        TestUser other = newUser();
        topUp(owner, newKey(), 1000);
        topUp(other, newKey(), 1000);
        int entries = entryCount(owner);

        assertThat(lockWallet(admin, owner).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertError(topUp(owner, newKey(), 100), HttpStatus.UNPROCESSABLE_ENTITY, "WALLET_LOCKED");
        assertError(transfer(owner, other.username(), newKey(), 100), HttpStatus.UNPROCESSABLE_ENTITY,
                "WALLET_LOCKED");
        assertError(transfer(other, owner.username(), newKey(), 100), HttpStatus.UNPROCESSABLE_ENTITY,
                "WALLET_LOCKED");
        assertThat(login(owner).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> wallet = get("/api/wallets/" + owner.walletId(), owner.token());
        assertThat(wallet.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(wallet.getBody().get("status").asText()).isEqualTo("LOCKED");
        assertBalanceMatchesLedger(owner, 1000);
        assertThat(entryCount(owner)).isEqualTo(entries);

        assertThat(unlockWallet(admin, owner).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertBalanceMatchesLedger(owner, 1000);
        assertThat(entryCount(owner)).isEqualTo(entries);

        assertThat(topUp(owner, newKey(), 100).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(transfer(owner, other.username(), newKey(), 300).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(transfer(other, owner.username(), newKey(), 200).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertBalanceMatchesLedger(owner, 1000);
        assertBalanceMatchesLedger(other, 1100);
    }

    @Test
    void walletRefusalsAreErrorsAndAuditedAgainstTheOwner() {
        TestUser admin = newAdmin();
        TestUser user = newUser();
        TestUser owner = newUser();
        long adminId = userId(admin);
        long ownerId = userId(owner);

        assertError(post("/api/admin/wallets/" + owner.walletId() + "/lock", user.token(), null, REASON),
                HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertError(post("/api/admin/wallets/" + owner.walletId() + "/unlock", user.token(), null, REASON),
                HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertError(lockWallet(admin, admin), HttpStatus.UNPROCESSABLE_ENTITY, "ADMIN_TARGET");
        assertError(post("/api/admin/wallets/" + UUID.randomUUID() + "/lock", admin.token(), null, REASON),
                HttpStatus.NOT_FOUND, "NOT_FOUND");
        lockWallet(admin, owner);
        assertError(lockWallet(admin, owner), HttpStatus.CONFLICT, "STATE_UNCHANGED");
        unlockWallet(admin, owner);

        String reason = "Owner reported the phone stolen";
        assertThat(adminEvents(adminId)).containsExactly(
                "WALLET_LOCK|FAILURE|" + adminId + "|" + reason,
                "WALLET_LOCK|FAILURE|null|" + reason,
                "WALLET_LOCK|SUCCESS|" + ownerId + "|" + reason,
                "WALLET_LOCK|FAILURE|" + ownerId + "|" + reason,
                "WALLET_UNLOCK|SUCCESS|" + ownerId + "|" + reason);
        assertThat(adminEvents(userId(user))).isEmpty();
        assertThat(jdbc.queryForObject("SELECT status FROM wallets WHERE public_id = ?::uuid", String.class,
                admin.walletId())).isEqualTo("ACTIVE");
    }

    // No API creates admins, so the role is set through the owner connection
    private TestUser newAdmin() {
        TestUser admin = newUser();
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = ?", admin.username());
        return admin;
    }

    private ResponseEntity<JsonNode> lockUser(TestUser admin, TestUser target, String body) {
        return post("/api/admin/users/" + userId(target) + "/lock", admin.token(), null, body);
    }

    private ResponseEntity<JsonNode> unlockUser(TestUser admin, TestUser target, String body) {
        return post("/api/admin/users/" + userId(target) + "/unlock", admin.token(), null, body);
    }

    private ResponseEntity<JsonNode> lockWallet(TestUser admin, TestUser owner) {
        return post("/api/admin/wallets/" + owner.walletId() + "/lock", admin.token(), null, REASON);
    }

    private ResponseEntity<JsonNode> unlockWallet(TestUser admin, TestUser owner) {
        return post("/api/admin/wallets/" + owner.walletId() + "/unlock", admin.token(), null, REASON);
    }

    private ResponseEntity<JsonNode> login(TestUser user) {
        return rest.postForEntity("/api/auth/login",
                Map.of("email", user.username() + "@example.com", "password", PASSWORD), JsonNode.class);
    }

    private ResponseEntity<JsonNode> refresh(String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, "refresh_token=" + refreshToken);
        return rest.exchange("/api/auth/refresh", HttpMethod.POST, new HttpEntity<>(headers), JsonNode.class);
    }

    private static String refreshCookieOf(ResponseEntity<JsonNode> response) {
        String cookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(cookie).as(String.valueOf(response.getBody())).startsWith("refresh_token=");
        return cookie.substring("refresh_token=".length(), cookie.indexOf(';'));
    }

    private long userId(TestUser user) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, user.username());
    }

    private boolean isActive(TestUser user) {
        return jdbc.queryForObject("SELECT is_active FROM users WHERE username = ?", Boolean.class,
                user.username());
    }

    private List<String> adminEvents(long actorId) {
        return jdbc.queryForList("SELECT concat_ws('|', action, outcome, coalesce(target_user_id::text, 'null'), "
                + "reason) FROM audit_events WHERE actor_user_id = ? "
                + "AND action IN ('USER_LOCK', 'USER_UNLOCK', 'WALLET_LOCK', 'WALLET_UNLOCK') ORDER BY id",
                String.class, actorId);
    }
}
