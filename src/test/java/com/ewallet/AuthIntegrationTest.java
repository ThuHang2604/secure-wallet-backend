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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class AuthIntegrationTest {

    private static final String PASSWORD = "integration-test-pw";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Autowired
    private TestRestTemplate rest;

    @Test
    void registerLoginAndAccessControl() {
        var register = rest.postForEntity("/api/auth/register",
                Map.of("username", "alice", "email", "alice@example.com", "password", PASSWORD), String.class);
        assertThat(register.getStatusCode()).isEqualTo(HttpStatus.OK);

        var login = rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", "alice@example.com", "password", PASSWORD)), JSON);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = (String) login.getBody().get("token");
        assertThat(token).isNotBlank();

        ResponseEntity<Map<String, Object>> me = get("/api/auth/me", token);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody())
                // No internal id
                .containsOnlyKeys("username", "email", "role")
                .containsEntry("email", "alice@example.com")
                .containsEntry("role", "USER");

        assertThat(get("/api/auth/me", null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(get("/api/admin/dashboard", token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void unhandledErrorsKeepTheirStatus() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_PLAIN);
        var unsupported = rest.exchange("/api/auth/login", HttpMethod.POST, new HttpEntity<>("x", headers), JSON);
        assertThat(unsupported.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(unsupported.getBody()).doesNotContainKey("trace");

        rest.postForEntity("/api/auth/register",
                Map.of("username", "bob", "email", "bob@example.com", "password", PASSWORD), String.class);
        String token = (String) rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", "bob@example.com", "password", PASSWORD)), JSON)
                .getBody().get("token");
        assertThat(get("/api/does-not-exist", token).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Without a token, unknown paths must still not reveal whether they exist
        assertThat(get("/api/does-not-exist", null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private ResponseEntity<Map<String, Object>> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JSON);
    }
}
