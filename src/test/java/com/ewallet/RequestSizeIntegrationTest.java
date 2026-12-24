package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "CORS_ALLOWED_ORIGINS=http://localhost:5173")
@Import(TestcontainersConfig.class)
class RequestSizeIntegrationTest {

    private static final int MAX_BYTES = 16 * 1024;

    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Test
    void aBodyUpToTheLimitIsRead() throws Exception {
        // 401 rather than 400: the whole JSON arrived and the login was tried
        assertThat(login(withLength(MAX_BYTES)).statusCode()).isEqualTo(401);
        assertThat(login(chunked(MAX_BYTES)).statusCode()).isEqualTo(401);
    }

    @Test
    void aLargerBodyIsRefusedWhetherItSaysItsLengthOrNot() throws Exception {
        for (BodyPublisher body : new BodyPublisher[] { withLength(MAX_BYTES + 1), chunked(MAX_BYTES + 1) }) {
            var response = login(body);

            assertThat(response.statusCode()).isEqualTo(413);
            assertThat(response.body()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"", "\"path\":\"/api/auth/login\"");
            // So that the web app can read the error
            assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
        }
    }

    private HttpResponse<String> login(BodyPublisher body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
                .version(HttpClient.Version.HTTP_1_1)
                .header("Content-Type", "application/json")
                .header("Origin", "http://localhost:5173")
                .POST(body)
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static BodyPublisher withLength(int size) {
        return BodyPublishers.ofByteArray(json(size));
    }

    private static BodyPublisher chunked(int size) {
        return BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(json(size)));
    }

    /** A valid login body, padded with spaces to an exact size. */
    private static byte[] json(int size) {
        String login = "{\"email\":\"nobody@example.com\",\"password\":\"integration-test-pw\"}";
        return (login + " ".repeat(size - login.length())).getBytes(StandardCharsets.US_ASCII);
    }
}
