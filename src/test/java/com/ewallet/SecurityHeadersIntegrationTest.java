package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** Outside the prod profile. ProductionProfileIntegrationTest covers prod. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class SecurityHeadersIntegrationTest {

    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Test
    void everyKindOfResponseHasTheHeaders() throws Exception {
        // Success, unauthenticated, bad input, no such page, and a URL the firewall refuses
        assertHeaders(get("/actuator/health"), 200);
        assertHeaders(get("/api/auth/me"), 401);
        assertHeaders(send(request("/api/auth/login").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{"))), 400);
        assertHeaders(get("/webjars/nothing"), 404);
        assertHeaders(get("/api/auth;x/me"), 400);
    }

    @Test
    void noStrictTransportSecurityOutsideProd() throws Exception {
        assertThat(get("/actuator/health").headers().firstValue("Strict-Transport-Security")).isEmpty();
    }

    @Test
    void refusedRequestsStartNoSession() throws Exception {
        var response = get("/api/auth/me");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().allValues("Set-Cookie")).isEmpty();
    }

    @Test
    void onlySwaggerUiMayLoadItsOwnFiles() throws Exception {
        var page = get("/swagger-ui/index.html");

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.headers().firstValue("Content-Security-Policy").orElseThrow())
                .startsWith("default-src 'self';")
                .contains("frame-ancestors 'none'");
        assertThat(get("/v3/api-docs").headers().firstValue("Content-Security-Policy").orElseThrow())
                .startsWith("default-src 'none';");
    }

    @Test
    void healthSaysOnlyUp() throws Exception {
        assertThat(get("/actuator/health").body()).isEqualTo("{\"status\":\"UP\"}");
    }

    private void assertHeaders(HttpResponse<String> response, int status) {
        String uri = response.uri().getPath();
        assertThat(response.statusCode()).as(uri).isEqualTo(status);
        assertThat(response.headers().allValues("X-Content-Type-Options")).as(uri).containsExactly("nosniff");
        assertThat(response.headers().allValues("X-Frame-Options")).as(uri).containsExactly("DENY");
        assertThat(response.headers().allValues("Referrer-Policy")).as(uri).containsExactly("no-referrer");
        assertThat(response.headers().allValues("Content-Security-Policy")).as(uri).containsExactly(
                "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).as(uri).contains("no-store");
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send(request(path).GET());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
