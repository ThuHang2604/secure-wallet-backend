package com.ewallet.security;

import com.ewallet.dto.ApiErrorResponse;
import com.ewallet.dto.ErrorCode;
import com.ewallet.exception.RateLimitedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;

@Component
public class SecurityExceptionHandler
        implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public SecurityExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception
    ) throws IOException {

        writeError(
                request,
                response,
                ErrorCode.UNAUTHENTICATED,
                "Authentication is required or the token is invalid"
        );
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException exception
    ) throws IOException {

        writeError(
                request,
                response,
                ErrorCode.ACCESS_DENIED,
                "You do not have permission to access this resource"
        );
    }

    /** For the rate limit filter, which runs before Spring MVC. */
    void tooManyRequests(HttpServletRequest request, HttpServletResponse response, Duration retryAfter)
            throws IOException {

        response.setHeader(HttpHeaders.RETRY_AFTER, RateLimitedException.retryAfterSeconds(retryAfter));
        writeError(request, response, ErrorCode.RATE_LIMITED, RateLimitedException.MESSAGE);
    }

    /** For the request size filter, which runs before Spring MVC. */
    void payloadTooLarge(HttpServletRequest request, HttpServletResponse response) throws IOException {

        writeError(request, response, ErrorCode.PAYLOAD_TOO_LARGE, "The request body is too large");
    }

    private void writeError(
            HttpServletRequest request,
            HttpServletResponse response,
            ErrorCode code,
            String message
    ) throws IOException {

        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        ApiErrorResponse error = ApiErrorResponse.of(code, message, request);

        objectMapper.writeValue(response.getWriter(), error);
    }
}