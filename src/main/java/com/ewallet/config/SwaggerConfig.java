package com.ewallet.config;

import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.ewallet.dto.ApiErrorResponse;
import com.ewallet.dto.ErrorCode;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.security.SecurityScheme;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

@Configuration
@OpenAPIDefinition
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT",
        in = SecuritySchemeIn.HEADER
)
public class SwaggerConfig {

    private static final String DESCRIPTION = """
            Secure Digital Wallet Backend API (simulated, no real money).

            ## Authentication
            Call `POST /api/auth/login`, then send `Authorization: Bearer <token>`. Access tokens expire \
            (15 minutes by default). Login also sets a `refresh_token` cookie: on `UNAUTHENTICATED`, call \
            `POST /api/auth/refresh` once, and log in again if that fails. A browser on another origin must \
            send login, refresh and logout with `credentials: 'include'`. Do not send the header to register \
            or login: an invalid or expired token is rejected there too.

            ## Errors
            Every error has the `ApiErrorResponse` body. Decide what to do and what to show from `code`, \
            which is stable; `message` is English text that may change.

            | Status | Code | Meaning |
            |---|---|---|
            %s
            ## Request IDs
            Every response has an `X-Request-Id` header, repeated as `requestId` in error bodies. A client may \
            send its own (1-64 characters of `A-Z a-z 0-9 . _ -`), otherwise one is generated.
            """.formatted(Arrays.stream(ErrorCode.values())
            .map(code -> "| %d | `%s` | %s |\n".formatted(code.status().value(), code, code.meaning()))
            .collect(Collectors.joining()));

    // Adds the responses declared with @ApiErrors, so each one uses the same error schema
    @Bean
    public OperationCustomizer apiErrorResponses() {
        return (operation, handlerMethod) -> {
            ApiErrors declared = handlerMethod.getMethodAnnotation(ApiErrors.class);
            if (declared == null) {
                return operation;
            }
            // RequestSizeFilter answers for every endpoint that takes a body
            Stream<ErrorCode> always = operation.getRequestBody() == null ? Stream.of(ErrorCode.INTERNAL_ERROR)
                    : Stream.of(ErrorCode.PAYLOAD_TOO_LARGE, ErrorCode.INTERNAL_ERROR);
            Stream.concat(Arrays.stream(declared.value()), always)
                    .collect(Collectors.groupingBy(code -> code.status().value(), TreeMap::new, Collectors.toList()))
                    .forEach((status, codes) -> operation.getResponses().addApiResponse(String.valueOf(status),
                            errorResponse(codes)));
            return operation;
        };
    }

    // The operations only refer to the schema, so it has to be registered
    @Bean
    public OpenApiCustomizer apiErrorSchema() {
        return openApi -> ModelConverters.getInstance().read(ApiErrorResponse.class)
                .forEach(openApi.getComponents()::addSchemas);
    }

    private static ApiResponse errorResponse(List<ErrorCode> codes) {
        String description = codes.stream()
                .map(code -> "`%s`: %s".formatted(code, code.meaning()))
                .collect(Collectors.joining("\n\n"));
        ApiResponse response = new ApiResponse()
                .description(description)
                .content(new Content().addMediaType("application/json",
                        new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiErrorResponse"))));
        if (codes.contains(ErrorCode.RATE_LIMITED)) {
            response.addHeaderObject(HttpHeaders.RETRY_AFTER, new Header()
                    .description("Seconds to wait before trying again")
                    .schema(new Schema<Integer>().type("integer")));
        }
        return response;
    }

    @Bean
    public OpenAPI eWalletOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("E-Wallet API")
                        .description(DESCRIPTION)
                        .version("v1.0")
                        .contact(new Contact()
                                .name("E-Wallet Team")
                                .email("admin@ewallet.com")))
                .addSecurityItem(
                        new SecurityRequirement()
                                .addList("bearerAuth")
                );
    }
}