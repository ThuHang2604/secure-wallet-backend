package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.containers.PostgreSQLContainer;

import com.ewallet.service.AdminAccountSetup;

// Its own admin settings make its own context, and so its own database
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "app.admin.username=" + AdminAccountSetupIntegrationTest.USERNAME,
        "app.admin.email=" + AdminAccountSetupIntegrationTest.EMAIL,
        "app.admin.password=" + AdminAccountSetupIntegrationTest.PASSWORD })
@Import(TestcontainersConfig.class)
class AdminAccountSetupIntegrationTest {

    static final String USERNAME = "setup-admin";
    static final String EMAIL = "setup-admin@example.com";
    static final String PASSWORD = "setup-test-admin-password";

    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private PostgreSQLContainer<?> postgres;

    @Autowired
    private AdminAccountSetup setup;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void theAdminCanLogInAndUseTheAdminApi() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token(EMAIL, PASSWORD));

        var response = rest.exchange("/api/admin/users", HttpMethod.GET, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc().queryForObject("SELECT count(*) FROM wallets WHERE user_id = ?", Long.class, adminId()))
                .isEqualTo(1);
    }

    @Test
    void thePasswordIsStoredAsABcryptHash() {
        String hash = passwordHash();

        assertThat(hash).startsWith("$2").isNotEqualTo(PASSWORD).doesNotContain(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
    }

    @Test
    void theCreationIsAuditedUnderTheStartupRequestId() {
        List<String> events = jdbc().queryForList(
                "SELECT action || ' ' || outcome || ' ' || request_id FROM audit_events WHERE actor_user_id = ?",
                String.class, adminId());

        assertThat(events).containsExactly("REGISTER SUCCESS startup");
    }

    @Test
    void runningAgainChangesNothing() throws Exception {
        long users = count("users");
        long events = count("audit_events");
        String hash = passwordHash();

        setup.run(null);

        assertThat(count("users")).isEqualTo(users);
        assertThat(count("audit_events")).isEqualTo(events);
        assertThat(passwordHash()).isEqualTo(hash);
    }

    @Test
    void registrationCannotChooseTheRole() {
        var response = rest.postForEntity("/api/auth/register", Map.of("username", "setup-mallory", "email",
                "setup-mallory@example.com", "password", "integration-test-pw", "role", "ADMIN"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc().queryForObject("SELECT role FROM users WHERE username = ?", String.class, "setup-mallory"))
                .isEqualTo("USER");
    }

    private String token(String email, String password) {
        ResponseEntity<Map<String, Object>> login = rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", password)), JSON);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) login.getBody().get("token");
    }

    private long adminId() {
        return jdbc().queryForObject("SELECT id FROM users WHERE email = ? AND role = 'ADMIN'", Long.class, EMAIL);
    }

    private String passwordHash() {
        return jdbc().queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, adminId());
    }

    private long count(String table) {
        return jdbc().queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private JdbcTemplate jdbc() {
        return TestcontainersConfig.ownerJdbc(postgres);
    }
}
