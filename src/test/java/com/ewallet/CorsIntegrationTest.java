package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import com.ewallet.security.ApiCors;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "CORS_ALLOWED_ORIGINS=http://localhost:5173, https://app.example.com")
@Import(TestcontainersConfig.class)
class CorsIntegrationTest {

    private static final String ALLOWED = "http://localhost:5173";
    private static final String OTHER = "https://evil.example.com";

    // TestRestTemplate may silently drop the Origin header; this client sends it
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Test
    void allowedOriginPassesPreflight() throws Exception {
        for (String origin : new String[] { ALLOWED, "https://app.example.com" }) {
            var response = preflight(origin, "GET", "authorization,x-request-id");

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(header(response, "Access-Control-Allow-Origin")).isEqualTo(origin);
            assertThat(header(response, "Access-Control-Allow-Methods")).isEqualTo("GET,POST,PATCH");
            assertThat(header(response, "Access-Control-Allow-Headers"))
                    .containsIgnoringCase("authorization")
                    .containsIgnoringCase("x-request-id");
            assertThat(header(response, "Access-Control-Allow-Credentials")).isNull();
        }
        assertThat(preflight(ALLOWED, "POST", "content-type,idempotency-key").statusCode()).isEqualTo(200);
    }

    @Test
    void allowedOriginCanReadErrorsAndTheRequestId() throws Exception {
        var response = get(ALLOWED);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(header(response, "Access-Control-Allow-Origin")).isEqualTo(ALLOWED);
        assertThat(header(response, "Access-Control-Expose-Headers")).isEqualTo("X-Request-Id, Retry-After");
        assertThat(header(response, "X-Request-Id")).isNotBlank();
    }

    @Test
    void otherOriginIsRejected() throws Exception {
        for (var response : List.of(preflight(OTHER, "GET", "authorization"), get(OTHER))) {
            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(header(response, "Access-Control-Allow-Origin")).isNull();
            assertThat(response.body())
                    .contains("\"code\":\"ACCESS_DENIED\"")
                    .contains("\"requestId\":\"" + header(response, "X-Request-Id") + "\"");
        }
    }

    @Test
    void cookiesAreAllowedOnlyWhereTheRefreshCookieIsUsed() throws Exception {
        for (String path : new String[] { "/api/auth/login", "/api/auth/refresh", "/api/auth/logout" }) {
            var response = send(request(ALLOWED, path)
                    .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                    .header("Access-Control-Request-Method", "POST"));

            assertThat(header(response, "Access-Control-Allow-Credentials")).as(path).isEqualTo("true");
            assertThat(header(response, "Access-Control-Allow-Origin")).as(path).isEqualTo(ALLOWED);
        }
    }

    // The CSRF defence for the origins SameSite=Strict lets through, such as another port on this host
    @Test
    void anotherOriginCannotUseOrEndASessionWithTheCookie() throws Exception {
        send(json("/api/auth/register", "{\"username\":\"csrf\",\"email\":\"csrf@example.com\","
                + "\"password\":\"integration-test-pw\"}"));
        String cookie = header(send(json("/api/auth/login",
                "{\"email\":\"csrf@example.com\",\"password\":\"integration-test-pw\"}")), "Set-Cookie")
                .split(";")[0];

        for (String origin : new String[] { "http://localhost:9999", OTHER, "null" }) {
            for (String path : new String[] { "/api/auth/logout", "/api/auth/refresh" }) {
                var response = send(post(origin, path, cookie));

                assertThat(response.statusCode()).as(origin + path).isEqualTo(403);
                assertThat(header(response, "Set-Cookie")).isNull();
            }
        }

        // Nothing above reached the session
        assertThat(send(post(ALLOWED, "/api/auth/refresh", cookie)).statusCode()).isEqualTo(200);
    }

    @Test
    void unusedMethodsAndHeadersAreRejected() throws Exception {
        assertThat(preflight(ALLOWED, "DELETE", "authorization").statusCode()).isEqualTo(403);
        assertThat(preflight(ALLOWED, "GET", "x-something-else").statusCode()).isEqualTo(403);
    }

    @Test
    void sameOriginRequestsAreNotAffected() throws Exception {
        // Swagger UI sends its own origin, which is not on the list
        assertThat(get("http://localhost:" + port).statusCode()).isEqualTo(401);
    }

    @Test
    void wildcardsAndMalformedOriginsStopStartup() {
        for (String origin : new String[] { "*", "null", "https://*.example.com", "localhost:5173",
                "https://app.example.com/path" }) {
            assertThatThrownBy(() -> ApiCors.filter(List.of(ALLOWED, origin), null))
                    .as(origin)
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    private HttpResponse<String> preflight(String origin, String method, String headers)
            throws IOException, InterruptedException {
        return send(request(origin)
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Access-Control-Request-Method", method)
                .header("Access-Control-Request-Headers", headers));
    }

    private HttpResponse<String> get(String origin) throws IOException, InterruptedException {
        return send(request(origin).GET());
    }

    private HttpRequest.Builder request(String origin) {
        return request(origin, "/api/auth/me");
    }

    private HttpRequest.Builder request(String origin, String path) {
        return HttpRequest.newBuilder(url(path)).header("Origin", origin);
    }

    private HttpRequest.Builder post(String origin, String path, String cookie) {
        return request(origin, path).POST(HttpRequest.BodyPublishers.noBody()).header("Cookie", cookie);
    }

    private HttpRequest.Builder json(String path, String body) {
        return HttpRequest.newBuilder(url(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
    }

    private URI url(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String header(HttpResponse<String> response, String name) {
        return response.headers().firstValue(name).orElse(null);
    }
}
