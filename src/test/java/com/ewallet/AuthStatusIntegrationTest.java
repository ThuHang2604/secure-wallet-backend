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
    private static final String OTHER_EMAIL = "frankother@example.com";
    private static final String PASSWORD = "integration-test-pw";
    private static final String ISSUER = "secure-wallet-backend";
    private static final String AUDIENCE = "secure-wallet-api";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Autowired
    private TestRestTemplate rest;

    // The sid of one of frank's open sessions, so that forged tokens differ from a real one by one defect
    private String sessionId;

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
    void loginIssuesAShortLivedHs256Token() {
        String token = (String) login(EMAIL, PASSWORD).getBody().get("token");

        var parsed = Jwts.parser().verifyWith(key(SECRET)).build().parseSignedClaims(token);
        assertThat(parsed.getHeader().getAlgorithm()).isEqualTo("HS256");
        var claims = parsed.getPayload();
        assertThat(claims.getIssuer()).isEqualTo(ISSUER);
        assertThat(claims.getAudience()).containsExactly(AUDIENCE);
        assertThat(Duration.between(claims.getIssuedAt().toInstant(), claims.getExpiration().toInstant()))
                .isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void onlyAValidHs256TokenIsAccepted() {
        sessionId = sessionIdOf(login(EMAIL, PASSWORD));
        rest.postForEntity("/api/auth/register",
                Map.of("username", "frankother", "email", OTHER_EMAIL, "password", PASSWORD), String.class);
        String othersSession = sessionIdOf(login(OTHER_EMAIL, PASSWORD));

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

        rejected.put("wrong issuer", sign(claims().issuer("someone-else")));
        rejected.put("no issuer", sign(claims().issuer(null)));
        rejected.put("wrong audience", sign(unaddressed().audience().add("another-api").and()));
        rejected.put("no audience", sign(unaddressed()));
        rejected.put("no expiry", sign(claims().expiration(null)));
        rejected.put("no sid", sign(claims().claim("sid", null)));
        rejected.put("unknown sid", sign(claims().claim("sid", UUID.randomUUID().toString())));
        rejected.put("sid of another user's open session", sign(claims().claim("sid", othersSession)));

        rejected.forEach((name, token) -> assertUnauthorized(name, me(token)));
    }

    private JwtBuilder claims() {
        return unaddressed().audience().add(AUDIENCE).and();
    }

    /** Everything but the audience, which the builder can add to but not replace. */
    private JwtBuilder unaddressed() {
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(EMAIL)
                .claim("sid", sessionId)
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(5))));
    }

    private static String sign(JwtBuilder token) {
        return token.signWith(key(SECRET), Jwts.SIG.HS256).compact();
    }

    private static String sessionIdOf(ResponseEntity<Map<String, Object>> login) {
        return Jwts.parser().verifyWith(key(SECRET)).build()
                .parseSignedClaims((String) login.getBody().get("token")).getPayload().get("sid", String.class);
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
