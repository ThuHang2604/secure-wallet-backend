package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.ewallet.repository.UserRepository;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class ValidationIntegrationTest {

    private static final String PASSWORD = "integration-test-pw";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private UserRepository users;

    @Test
    void invalidRegisterInputIsAValidationError() {
        Map<String, Map<String, Object>> invalid = new LinkedHashMap<>();
        invalid.put("empty object", Map.of());
        invalid.put("blank username", body("username", "   "));
        invalid.put("short username", body("username", "ab"));
        invalid.put("long username", body("username", "a".repeat(51)));
        invalid.put("too short once trimmed", body("username", "  ab  "));
        for (String username : new String[] { "has space", "user@name", "slash/name", "<script>", "josé",
                "tab\tname", "zero\u200Bwidth" }) {
            invalid.put("username " + username, body("username", username));
        }
        invalid.put("blank email", body("email", "   "));
        invalid.put("email without @", body("email", "not-an-email"));
        invalid.put("long email", body("email", "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63)
                + "." + "d".repeat(60) + ".com"));
        invalid.put("missing password", body("password", null));
        invalid.put("short password", body("password", "short"));
        invalid.put("long password", body("password", "p".repeat(73)));
        // 40 characters, but 80 bytes
        invalid.put("password over 72 bytes", body("password", "é".repeat(40)));
        long usersBefore = users.count();

        invalid.forEach((name, request) -> {
            var response = post("/api/auth/register", request);
            assertThat(response.getStatusCode()).as(name).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).as(name).containsEntry("code", "VALIDATION_ERROR");
        });

        assertThat(users.count()).isEqualTo(usersBefore);
    }

    @Test
    void emailIsTrimmedAndLowercasedOnRegisterAndLogin() {
        var register = rest.postForEntity("/api/auth/register",
                Map.of("username", "grace", "email", "  Grace.Hopper@Example.COM  ", "password", PASSWORD),
                String.class);
        assertThat(register.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(users.findByEmail("grace.hopper@example.com")).isPresent();

        var login = post("/api/auth/login",
                Map.of("email", " GRACE.hopper@example.com ", "password", PASSWORD));
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody()).containsEntry("email", "grace.hopper@example.com");

        var duplicate = post("/api/auth/register",
                Map.of("username", "grace2", "email", "grace.HOPPER@example.com", "password", PASSWORD));
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void usernameIsUniqueIgnoringCaseButKeepsItsCase() {
        rest.postForEntity("/api/auth/register",
                Map.of("username", "NoraK", "email", "nora@example.com", "password", PASSWORD), String.class);

        for (String variant : new String[] { "norak", "NORAK", "NoraK" }) {
            var duplicate = post("/api/auth/register",
                    Map.of("username", variant, "email", "second@example.com", "password", PASSWORD));
            assertThat(duplicate.getStatusCode()).as(variant).isEqualTo(HttpStatus.CONFLICT);
            assertThat(duplicate.getBody()).as(variant)
                    .containsEntry("code", "CONFLICT")
                    .containsEntry("message", "Username already exists");
        }

        var login = post("/api/auth/login", Map.of("email", "nora@example.com", "password", PASSWORD));
        assertThat(login.getBody()).containsEntry("username", "NoraK");
    }

    @Test
    void usernameIsTrimmedAndMayUseTheAllowedCharacters() {
        for (String[] sample : new String[][] {
                { "  rita  ", "rita" },
                { "Sam.O_Neil-99", "Sam.O_Neil-99" },
                { "abc", "abc" },
                { "u".repeat(50), "u".repeat(50) } }) {
            String email = "name" + sample[1].length() + "@example.com";
            var register = rest.postForEntity("/api/auth/register",
                    Map.of("username", sample[0], "email", email, "password", PASSWORD), String.class);

            assertThat(register.getStatusCode()).as(sample[0]).isEqualTo(HttpStatus.OK);
            assertThat(users.findByEmail(email).orElseThrow().getUsername()).isEqualTo(sample[1]);
        }

        var duplicate = post("/api/auth/register",
                Map.of("username", " RITA ", "email", "rita2@example.com", "password", PASSWORD));
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    /** A valid registration with one field replaced, or removed when the value is null. */
    private Map<String, Object> body(String field, String value) {
        Map<String, Object> body = new HashMap<>(
                Map.of("username", "heidi", "email", "heidi@example.com", "password", PASSWORD));
        if (value == null) {
            body.remove(field);
        } else {
            body.put(field, value);
        }
        return body;
    }

    private ResponseEntity<Map<String, Object>> post(String path, Map<String, ?> body) {
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body), JSON);
    }
}
