package com.ewallet.dto;

import java.time.Instant;

import org.springframework.http.HttpStatus;

import com.ewallet.web.RequestIdFilter;

import jakarta.servlet.http.HttpServletRequest;

/** The body of every error response. */
public record ApiErrorResponse(Instant timestamp, int status, String code, String message, String path,
        String requestId) {

    public static ApiErrorResponse of(HttpStatus status, String code, String message, String path,
            HttpServletRequest request) {
        return new ApiErrorResponse(Instant.now(), status.value(), code, message, path,
                (String) request.getAttribute(RequestIdFilter.ATTRIBUTE));
    }

    public static ApiErrorResponse of(HttpStatus status, String code, String message, HttpServletRequest request) {
        return of(status, code, message, request.getRequestURI(), request);
    }

    /** For errors with no specific message: only the status is described, never the cause. */
    public static ApiErrorResponse of(HttpStatus status, String path, HttpServletRequest request) {
        String code = status == HttpStatus.INTERNAL_SERVER_ERROR ? "INTERNAL_ERROR" : status.name();
        return of(status, code, status.getReasonPhrase(), path, request);
    }
}
