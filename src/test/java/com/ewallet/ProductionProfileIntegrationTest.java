package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import com.ewallet.security.ProxySecretFilter;
import com.fasterxml.jackson.databind.JsonNode;

// The connection itself comes from TestcontainersConfig; these only satisfy ProductionChecks
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "DB_URL=jdbc:postgresql://unused/unused?logServerErrorDetail=false",
        "DB_PASSWORD=unused",
        "DB_APP_PASSWORD=unused",
        "JWT_SECRET=${random.uuid}${random.uuid}",
        "PROXY_SECRET=" + ProductionProfileIntegrationTest.PROXY_SECRET })
@ActiveProfiles("prod")
@Import(TestcontainersConfig.class)
class ProductionProfileIntegrationTest {

    static final String PROXY_SECRET = "integration-test-proxy-secret";

    private static final Map<String, String> CREDENTIALS = Map.of("email", "prod@example.com", "password",
            "integration-test-pw");

    @Autowired
    private TestRestTemplate rest;

    @Test
    void apiDocumentationIsNotServed() {
        for (String path : new String[] { "/swagger-ui", "/swagger-ui.html", "/swagger-ui/index.html",
                "/v3/api-docs", "/v3/api-docs/swagger-config", "/webjars/swagger-ui/index.html" }) {
            assertThat(get(path, null).getStatusCode().value()).as(path).isEqualTo(404);
        }
    }

    @Test
    void healthIsTheOnlyActuatorEndpoint() {
        ResponseEntity<String> health = get("/actuator/health", null);
        assertThat(health.getStatusCode().value()).isEqualTo(200);
        assertThat(health.getBody()).isEqualTo("{\"status\":\"UP\"}");

        String token = accessToken();
        for (String path : new String[] { "/actuator", "/actuator/info", "/actuator/env", "/actuator/beans",
                "/actuator/configprops", "/actuator/metrics", "/actuator/loggers", "/actuator/mappings",
                "/actuator/heapdump", "/actuator/health/db" }) {
            assertThat(get(path, null).getStatusCode().value()).as(path).isEqualTo(401);
            assertThat(get(path, token).getStatusCode().value()).as(path).isEqualTo(404);
        }
    }

    @Test
    void responsesRequireHttpsFromThenOn() {
        for (String path : new String[] { "/actuator/health", "/api/auth/me" }) {
            HttpHeaders headers = get(path, null).getHeaders();

            assertThat(headers.getFirst("Strict-Transport-Security")).as(path)
                    .isEqualTo("max-age=31536000 ; includeSubDomains");
            assertThat(headers.getFirst("Content-Security-Policy")).as(path).startsWith("default-src 'none';");
        }
    }

    @Test
    void theRefreshCookieIsSecure() {
        accessToken();

        assertThat(login().getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Secure", "HttpOnly");
    }

    @Test
    void aRequestThatWentAroundTheProxyIsRefused() {
        String token = accessToken(); // so that only the proxy secret can be the reason

        for (String secret : new String[] { null, "", "wrong", PROXY_SECRET + "x" }) {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            headers.set("X-Forwarded-For", "198.51.100.7");
            if (secret != null) {
                headers.set(ProxySecretFilter.HEADER, secret);
            }

            assertThat(rest.exchange("/api/auth/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class)
                    .getBody().get("code").asText()).as("secret: " + secret).isEqualTo("ACCESS_DENIED");
            assertThat(rest.exchange("/api/auth/login", HttpMethod.POST, new HttpEntity<>(CREDENTIALS, headers),
                    JsonNode.class).getStatusCode().value()).as("secret: " + secret).isEqualTo(403);
        }
        assertThat(get("/api/auth/me", token).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void theHostCanCheckHealthWithoutTheProxy() {
        assertThat(rest.getForEntity("/actuator/health", String.class).getStatusCode().value()).isEqualTo(200);
    }

    private String accessToken() {
        rest.postForEntity("/api/auth/register", throughProxy(Map.of("username", "prod-user", "email",
                "prod@example.com", "password", "integration-test-pw")), String.class);
        return login().getBody().get("token").asText();
    }

    private ResponseEntity<JsonNode> login() {
        return rest.postForEntity("/api/auth/login", throughProxy(CREDENTIALS), JsonNode.class);
    }

    private static HttpEntity<Map<String, String>> throughProxy(Map<String, String> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(ProxySecretFilter.HEADER, PROXY_SECRET);
        return new HttpEntity<>(body, headers);
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(ProxySecretFilter.HEADER, PROXY_SECRET);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }
}
