package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;

import com.fasterxml.jackson.databind.JsonNode;

/** The frontend is built from this document. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class OpenApiDocsIntegrationTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void errorFormatAndCodesAreDocumented() {
        JsonNode schema = apiDocs().at("/components/schemas/ApiErrorResponse");

        assertThat(schema.get("properties").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("timestamp", "status", "code", "message", "path", "requestId");
        // Clients depend on these names: this list may grow, but nothing in it may change
        assertThat(schema.at("/properties/code/enum")).extracting(JsonNode::asText).containsExactlyInAnyOrder(
                "VALIDATION_ERROR", "MALFORMED_REQUEST", "BAD_REQUEST", "INVALID_CREDENTIALS", "UNAUTHENTICATED",
                "ACCESS_DENIED", "NOT_FOUND", "METHOD_NOT_ALLOWED", "NOT_ACCEPTABLE", "CONFLICT",
                "UNSUPPORTED_MEDIA_TYPE", "INTERNAL_ERROR", "IDEMPOTENCY_CONFLICT", "WALLET_LOCKED",
                "LIMIT_EXCEEDED", "DAILY_LIMIT_EXCEEDED", "INSUFFICIENT_FUNDS", "RECIPIENT_NOT_FOUND", "SAME_WALLET",
                "CURRENCY_MISMATCH", "RATE_LIMITED", "ADMIN_TARGET", "STATE_UNCHANGED");
    }

    @Test
    void eachEndpointListsItsStatusCodes() {
        JsonNode docs = apiDocs();

        assertStatuses(docs, "/paths/~1api~1auth~1register/post", "200", "400", "401", "409", "415", "429", "500");
        assertStatuses(docs, "/paths/~1api~1auth~1login/post", "200", "400", "401", "415", "429", "500");
        assertStatuses(docs, "/paths/~1api~1auth~1refresh/post", "200", "401", "403", "429", "500");
        assertStatuses(docs, "/paths/~1api~1auth~1logout/post", "204", "403", "500");
        assertStatuses(docs, "/paths/~1api~1auth~1me/get", "200", "401", "500");
        assertStatuses(docs, "/paths/~1api~1users~1me/get", "200", "401", "500");
        assertStatuses(docs, "/paths/~1api~1users~1me/patch", "200", "400", "401", "415", "500");
        assertStatuses(docs, "/paths/~1api~1users~1me~1password/patch", "204", "400", "401", "415", "429", "500");
        assertStatuses(docs, "/paths/~1api~1admin~1dashboard/get", "200", "401", "403", "500");
        assertStatuses(docs, "/paths/~1api~1admin~1users/get", "200", "400", "401", "403", "500");
        assertStatuses(docs, "/paths/~1api~1admin~1transactions/get", "200", "400", "401", "403", "500");
        assertStatuses(docs, "/paths/~1api~1admin~1audit-logs/get", "200", "400", "401", "403", "500");
        for (String action : new String[] { "lock", "unlock" }) {
            assertStatuses(docs, "/paths/~1api~1admin~1users~1{id}~1" + action + "/post",
                    "204", "400", "401", "403", "404", "409", "415", "422", "500");
            assertStatuses(docs, "/paths/~1api~1admin~1wallets~1{walletId}~1" + action + "/post",
                    "204", "400", "401", "403", "404", "409", "415", "422", "500");
        }
        assertStatuses(docs, "/paths/~1api~1wallets/get", "200", "401", "500");
        assertStatuses(docs, "/paths/~1api~1wallets~1{publicId}/get", "200", "400", "401", "404", "500");
        assertStatuses(docs, "/paths/~1api~1wallets~1{publicId}~1top-ups/post",
                "200", "400", "401", "404", "409", "415", "422", "500");
        assertStatuses(docs, "/paths/~1api~1transfers/post",
                "200", "400", "401", "404", "409", "415", "422", "429", "500");
        assertThat(docs.at("/paths/~1api~1transfers/post/responses/429/headers/Retry-After").isMissingNode())
                .isFalse();
        assertStatuses(docs, "/paths/~1api~1transactions/get", "200", "400", "401", "500");
        assertStatuses(docs, "/paths/~1api~1transactions~1{id}/get", "200", "400", "401", "404", "500");
    }

    @Test
    void walletResponseExposesOnlyItsOwnFields() {
        JsonNode docs = apiDocs();

        assertThat(docs.at("/paths/~1api~1wallets/get/responses/200/content/application~1json/schema/items/$ref")
                .asText()).isEqualTo("#/components/schemas/WalletResponse");
        assertThat(docs.at("/components/schemas/WalletResponse/properties").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "currency", "balance", "status");
        assertThat(docs.at("/components/schemas/WalletResponse/properties/balance/type").asText())
                .isEqualTo("string");
    }

    @Test
    void topUpRequiresTheIdempotencyKeyAndTakesTheAmountAsAString() {
        JsonNode docs = apiDocs();

        JsonNode parameters = docs.at("/paths/~1api~1wallets~1{publicId}~1top-ups/post/parameters");
        assertThat(parameters).filteredOn(p -> p.get("name").asText().equals("Idempotency-Key"))
                .singleElement()
                .satisfies(p -> assertThat(p.get("required").asBoolean()).isTrue());
        assertThat(docs.at("/components/schemas/TopUpRequest/properties/amount/type").asText()).isEqualTo("string");
    }

    @Test
    void onlyMeNeedsABearerTokenUnderAuth() {
        JsonNode docs = apiDocs();

        assertThat(docs.at("/paths/~1api~1auth~1register/post/security")).isEmpty();
        assertThat(docs.at("/paths/~1api~1auth~1login/post/security")).isEmpty();
        assertThat(docs.at("/paths/~1api~1auth~1refresh/post/security")).isEmpty();
        assertThat(docs.at("/paths/~1api~1auth~1logout/post/security")).isEmpty();
        assertThat(docs.at("/security/0/bearerAuth").isMissingNode()).isFalse();
        assertThat(docs.at("/paths/~1api~1auth~1me/get/security").isMissingNode()).isTrue();
    }

    @Test
    void jsonResponsesAreDeclaredAsJson() {
        JsonNode docs = apiDocs();

        assertThat(docs.at("/paths/~1api~1auth~1login/post/responses/200/content/application~1json/schema/$ref")
                .asText()).isEqualTo("#/components/schemas/LoginResponse");
        assertThat(docs.at("/paths/~1api~1auth~1me/get/responses/200/content/application~1json/schema/$ref")
                .asText()).isEqualTo("#/components/schemas/UserResponse");
    }

    @Test
    void currentUserResponseHasNoInternalId() {
        assertThat(apiDocs().at("/components/schemas/UserResponse/properties").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("username", "email", "role");
    }

    private void assertStatuses(JsonNode docs, String operation, String... statuses) {
        JsonNode responses = docs.at(operation + "/responses");
        assertThat(responses.fieldNames()).as(operation).toIterable().containsExactlyInAnyOrder(statuses);
        for (String status : statuses) {
            if (!status.startsWith("2")) {
                assertThat(responses.at("/" + status + "/content/application~1json/schema/$ref").asText())
                        .as(operation + " " + status)
                        .isEqualTo("#/components/schemas/ApiErrorResponse");
            }
        }
    }

    private JsonNode apiDocs() {
        return rest.getForObject("/v3/api-docs", JsonNode.class);
    }
}
