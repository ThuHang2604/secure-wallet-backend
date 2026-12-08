package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;

import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * docs/openapi.json is the committed copy of the API document. After changing the API, regenerate it:
 * {@code ./mvnw test -Dtest=OpenApiSpecFileTest -Dopenapi.update=true}
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class OpenApiSpecFileTest {

    // Maven runs tests from target/ and sets basedir; an IDE runs them from the project root
    private static final Path SPEC = Path.of(System.getProperty("basedir", ""), "docs", "openapi.json");

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private TestRestTemplate rest;

    @Test
    void committedSpecMatchesTheApplication() throws IOException {
        ObjectNode spec = (ObjectNode) json.readTree(rest.getForObject("/v3/api-docs", String.class));
        // The address the document was requested from, here a random test port
        spec.remove("servers");

        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(SPEC, prettyPrint(spec));
        }

        assertThat(SPEC).exists();
        assertThat(json.readTree(Files.readString(SPEC)))
                .withFailMessage("docs/openapi.json is out of date. Regenerate it with: "
                        + "./mvnw test -Dtest=OpenApiSpecFileTest -Dopenapi.update=true")
                .isEqualTo(spec);
    }

    // Sorted keys and fixed line endings, so a regenerated file differs only where the API does
    private String prettyPrint(ObjectNode spec) throws IOException {
        DefaultIndenter indenter = new DefaultIndenter("  ", "\n");
        return json.writer(new DefaultPrettyPrinter().withObjectIndenter(indenter).withArrayIndenter(indenter))
                .with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .writeValueAsString(json.treeToValue(spec, Object.class)) + "\n";
    }
}
