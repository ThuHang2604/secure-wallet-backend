package com.ewallet.dto;

import java.time.Instant;

import org.springframework.http.HttpStatus;

import com.ewallet.web.RequestIdFilter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;

/** The body of every error response. */
@Schema(description = "The body of every error response",
        requiredProperties = { "timestamp", "status", "code", "message", "path", "requestId" })
public record ApiErrorResponse(
        Instant timestamp,
        @Schema(description = "HTTP status code", example = "409") int status,
        @Schema(description = "Stable identifier of the error") ErrorCode code,
        @Schema(description = "English text for people; may change", example = "Email already in use") String message,
        @Schema(example = "/api/auth/register") String path,
        @Schema(description = "Same value as the X-Request-Id response header") String requestId) {

    public static ApiErrorResponse of(ErrorCode code, String message, HttpServletRequest request) {
        return create(code.status(), code, message, request.getRequestURI(), request);
    }

    /** For errors with no specific message: only the status is described, never the cause. */
    public static ApiErrorResponse of(HttpStatus status, String path, HttpServletRequest request) {
        return create(status, ErrorCode.forStatus(status), status.getReasonPhrase(), path, request);
    }

    private static ApiErrorResponse create(HttpStatus status, ErrorCode code, String message, String path,
            HttpServletRequest request) {
        return new ApiErrorResponse(Instant.now(), status.value(), code, message, path,
                (String) request.getAttribute(RequestIdFilter.ATTRIBUTE));
    }
}
