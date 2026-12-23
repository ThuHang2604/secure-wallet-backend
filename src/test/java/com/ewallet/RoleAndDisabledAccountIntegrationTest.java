package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class RoleAndDisabledAccountIntegrationTest {

    private static final String PASSWORD = "integration-test-pw";
    private static final String ADMIN_USERS = "/api/admin/users";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private PostgreSQLContainer<?> postgres;

    @Test
    void userRoleIsForbiddenFromAdminPaths() {
        register("oscar");
        String token = token("oscar");

        // Includes a path with no handler: the rule covers everything under /api/admin
        for (String path : new String[] { ADMIN_USERS, "/api/admin/anything" }) {
            var response = get(path, token);
            assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(response.getBody()).as(path).contains("\"code\":\"ACCESS_DENIED\"");
        }
    }

    @Test
    void adminRoleCanListUsers() {
        register("peggy");
        // No API creates admins, so the role is set directly
        update("peggy", "role = 'ADMIN'");

        var response = get(ADMIN_USERS, token("peggy"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"items\":[", "\"totalItems\":", "\"totalPages\":");
    }

    @Test
    void disabledUserCannotLogInOrUseAnExistingToken() {
        register("quinn");
        String token = token("quinn");
        assertThat(get("/api/auth/me", token).getStatusCode()).isEqualTo(HttpStatus.OK);

        update("quinn", "is_active = false");

        var login = login("quinn");
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        // Same answer as a wrong password, so it does not reveal that the account is disabled
        assertThat(login.getBody())
                .containsEntry("code", "INVALID_CREDENTIALS")
                .containsEntry("message", "Invalid credentials");

        var me = get("/api/auth/me", token);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(me.getBody()).contains("\"code\":\"UNAUTHENTICATED\"");
    }

    private void register(String username) {
        rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", username + "@example.com", "password", PASSWORD),
                String.class);
    }

    private ResponseEntity<Map<String, Object>> login(String username) {
        return rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", username + "@example.com", "password", PASSWORD)), JSON);
    }

    private String token(String username) {
        return (String) login(username).getBody().get("token");
    }

    // As the owner: the application itself is not allowed to change users
    private void update(String username, String change) {
        TestcontainersConfig.ownerJdbc(postgres)
                .update("UPDATE users SET " + change + " WHERE email = ?", username + "@example.com");
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }
}
