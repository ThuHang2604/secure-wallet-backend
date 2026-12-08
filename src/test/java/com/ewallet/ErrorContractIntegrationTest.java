package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.Filter;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({ TestcontainersConfig.class, ErrorContractIntegrationTest.FailingEndpoints.class })
class ErrorContractIntegrationTest {

    private static final String PASSWORD = "integration-test-pw";
    private static final String SECRET_DETAIL = "internal-detail-that-must-not-leak";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Autowired
    private TestRestTemplate rest;

    @TestConfiguration(proxyBeanMethods = false)
    static class FailingEndpoints {

        @RestController
        static class FailingController {
            @GetMapping("/test/controller-failure")
            String fail() {
                throw new IllegalStateException(SECRET_DETAIL);
            }
        }

        // Fails before Spring MVC, so only the /error path can answer
        @Bean
        FilterRegistrationBean<Filter> failingFilter() {
            var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
                throw new IOException(SECRET_DETAIL);
            });
            registration.addUrlPatterns("/test/filter-failure");
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
            return registration;
        }
    }

    @Test
    void frameworkAndServerErrorsUseTheErrorContract() {
        String token = registerAndLogin("carol");

        assertError(exchange(HttpMethod.GET, "/api/does-not-exist", token),
                HttpStatus.NOT_FOUND, "NOT_FOUND", "/api/does-not-exist");

        var wrongMethod = exchange(HttpMethod.GET, "/api/auth/login", null);
        assertError(wrongMethod, HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "/api/auth/login");
        assertThat(wrongMethod.getHeaders().getAllow()).contains(HttpMethod.POST);

        HttpHeaders text = new HttpHeaders();
        text.setContentType(MediaType.TEXT_PLAIN);
        assertError(rest.exchange("/api/auth/login", HttpMethod.POST, new HttpEntity<>("x", text), JSON),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "/api/auth/login");

        assertError(exchange(HttpMethod.GET, "/test/controller-failure", token),
                HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "/test/controller-failure");

        assertError(exchange(HttpMethod.GET, "/test/filter-failure", null),
                HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "/test/filter-failure");

        assertError(exchange(HttpMethod.GET, "/api/auth/me", null),
                HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "/api/auth/me");

        assertError(exchange(HttpMethod.GET, "/api/admin/dashboard", token),
                HttpStatus.FORBIDDEN, "ACCESS_DENIED", "/api/admin/dashboard");
    }

    @Test
    void duplicateUsernameOrEmailIsAConflict() {
        registerAndLogin("dave");

        assertError(register("dave", "other@example.com"),
                HttpStatus.CONFLICT, "CONFLICT", "/api/auth/register");
        assertError(register("other", "dave@example.com"),
                HttpStatus.CONFLICT, "CONFLICT", "/api/auth/register");
    }

    @Test
    void requestIdIsEchoedWhenSafeAndReplacedOtherwise() {
        var accepted = getMe("client-id-123");
        assertThat(accepted.getHeaders().getFirst("X-Request-Id")).isEqualTo("client-id-123");
        assertThat(accepted.getBody()).containsEntry("requestId", "client-id-123");

        for (String unsafe : new String[] { "has spaces", "a".repeat(65), "<script>" }) {
            String assigned = getMe(unsafe).getHeaders().getFirst("X-Request-Id");
            assertThat(assigned).isNotEqualTo(unsafe);
            UUID.fromString(assigned);
        }
    }

    private ResponseEntity<Map<String, Object>> getMe(String requestId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Request-Id", requestId);
        return rest.exchange("/api/auth/me", HttpMethod.GET, new HttpEntity<>(headers), JSON);
    }

    private void assertError(ResponseEntity<Map<String, Object>> response, HttpStatus status, String code,
            String path) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody())
                .containsOnlyKeys("timestamp", "status", "code", "message", "path", "requestId")
                .containsEntry("status", status.value())
                .containsEntry("code", code)
                .containsEntry("path", path)
                .containsEntry("requestId", response.getHeaders().getFirst("X-Request-Id"));
        Instant.parse((String) response.getBody().get("timestamp"));
        assertThat(response.getBody().toString()).doesNotContain(SECRET_DETAIL);
    }

    private ResponseEntity<Map<String, Object>> register(String username, String email) {
        return rest.exchange("/api/auth/register", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", username, "email", email, "password", PASSWORD)), JSON);
    }

    private String registerAndLogin(String username) {
        String email = username + "@example.com";
        rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", PASSWORD), String.class);
        return (String) rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD)), JSON).getBody().get("token");
    }

    private ResponseEntity<Map<String, Object>> exchange(HttpMethod method, String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return rest.exchange(path, method, new HttpEntity<>(headers), JSON);
    }
}
