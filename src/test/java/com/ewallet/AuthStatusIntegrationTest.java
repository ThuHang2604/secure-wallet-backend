package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class AuthStatusIntegrationTest {

    // Known to the test so it can forge tokens; long enough for HS512
    private static final String SECRET = UUID.randomUUID().toString() + UUID.randomUUID();
    private static final String EMAIL = "frank@example.com";
    private static final String PASSWORD = "integration-test-pw";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Autowired
    private TestRestTemplate rest;

    @DynamicPropertySource
    static void jwtSecret(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> SECRET);
    }

    @BeforeEach
    void registerUser() {
        // A repeat registration is rejected, which is fine here
        rest.postForEntity("/api/auth/register",
                Map.of("username", "frank", "email", EMAIL, "password", PASSWORD), String.class);
    }

    @Test
    void wrongCredentialsAreUnauthorized() {
        assertInvalidCredentials(login(EMAIL, "wrong-password"));
        assertInvalidCredentials(login("nobody@example.com", PASSWORD));
    }

    @Test
    void loginIssuesAnHs256Token() {
        String token = (String) login(EMAIL, PASSWORD).getBody().get("token");

        var parsed = Jwts.parser().verifyWith(key(SECRET)).build().parseSignedClaims(token);
        assertThat(parsed.getHeader().getAlgorithm()).isEqualTo("HS256");
    }

    @Test
    void onlyAValidHs256TokenIsAccepted() {
        // Control: proves the tokens below are rejected for their defect and nothing else
        assertThat(me(claims().signWith(key(SECRET), Jwts.SIG.HS256).compact()).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        Map<String, String> rejected = new LinkedHashMap<>();
        rejected.put("no token", null);
        rejected.put("not a JWT", "not-a-jwt");
        rejected.put("empty parts", "..");
        rejected.put("undecodable parts", "aaa.bbb.ccc");
        rejected.put("bad signature",
                claims().signWith(key("another-secret-".repeat(5)), Jwts.SIG.HS256).compact());
        rejected.put("expired", claims()
                .expiration(Date.from(Instant.now().minus(Duration.ofMinutes(1))))
                .signWith(key(SECRET), Jwts.SIG.HS256)
                .compact());
        rejected.put("alg=none", claims().compact());
        rejected.put("HS384 with the right secret", claims().signWith(key(SECRET), Jwts.SIG.HS384).compact());
        rejected.put("HS512 with the right secret", claims().signWith(key(SECRET), Jwts.SIG.HS512).compact());
        rejected.put("RS256", claims().signWith(Jwts.SIG.RS256.keyPair().build().getPrivate()).compact());

        rejected.forEach((name, token) -> assertUnauthorized(name, me(token)));
    }

    private JwtBuilder claims() {
        return Jwts.builder()
                .subject(EMAIL)
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(5))));
    }

    private static SecretKey key(String secret) {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private ResponseEntity<Map<String, Object>> login(String email, String password) {
        return rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", password)), JSON);
    }

    private ResponseEntity<Map<String, Object>> me(String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return rest.exchange("/api/auth/me", HttpMethod.GET, new HttpEntity<>(headers), JSON);
    }

    private void assertInvalidCredentials(ResponseEntity<Map<String, Object>> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody())
                .containsEntry("code", "INVALID_CREDENTIALS")
                .containsEntry("message", "Invalid credentials");
    }

    private void assertUnauthorized(String name, ResponseEntity<Map<String, Object>> response) {
        assertThat(response.getStatusCode()).as(name).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).as(name)
                .containsOnlyKeys("timestamp", "status", "code", "message", "path", "requestId")
                .containsEntry("status", 401)
                .containsEntry("code", "UNAUTHENTICATED")
                .containsEntry("path", "/api/auth/me");
    }
}
