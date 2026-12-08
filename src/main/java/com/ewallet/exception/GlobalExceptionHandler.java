package com.ewallet.exception;

import com.ewallet.dto.ApiErrorResponse;
import com.ewallet.dto.ErrorCode;
import com.ewallet.web.UnexpectedErrors;

import jakarta.servlet.http.HttpServletRequest;

import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** The base class covers Spring MVC's own errors (404, 405, 415...). */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Object> handleApiException(ApiException ex, HttpServletRequest request) {
        return error(ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<Object> handleBadRequestException(BadRequestException ex, HttpServletRequest request) {
        return error(ErrorCode.BAD_REQUEST, ex.getMessage(), request);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Object> handleNotFoundException(NotFoundException ex, HttpServletRequest request) {
        return error(ErrorCode.NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<Object> handleConflictException(ConflictException ex, HttpServletRequest request) {
        return error(ErrorCode.CONFLICT, ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<Object> handleInvalidCredentialsException(InvalidCredentialsException ex,
            HttpServletRequest request) {
        return error(ErrorCode.INVALID_CREDENTIALS, ex.getMessage(), request);
    }

    @ExceptionHandler(RateLimitedException.class)
    public ResponseEntity<Object> handleRateLimitedException(RateLimitedException ex, HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, RateLimitedException.retryAfterSeconds(ex.getRetryAfter()));
        ErrorCode code = ErrorCode.RATE_LIMITED;
        return json(code.status(), headers, ApiErrorResponse.of(code, ex.getMessage(), request));
    }

    // Left to Spring Security, which answers 401 or 403; the catch-all below would make them 500
    @ExceptionHandler({ AuthenticationException.class, AccessDeniedException.class })
    public void rethrowSecurityException(RuntimeException ex) {
        throw ex;
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpectedException(Exception ex, HttpServletRequest request) {
        UnexpectedErrors.log(request, ex);
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        return json(status, new HttpHeaders(), ApiErrorResponse.of(status, request.getRequestURI(), request));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // Messages only: rejected values may contain passwords
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return error(ErrorCode.VALIDATION_ERROR, message, servletRequest(request));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return error(ErrorCode.MALFORMED_REQUEST, "Request body is missing or not valid JSON", servletRequest(request));
    }

    // All other Spring MVC exceptions end up here; their default bodies quote exception details
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        HttpServletRequest servletRequest = servletRequest(request);
        HttpStatus status = HttpStatus.valueOf(statusCode.value());
        if (status.is5xxServerError()) {
            UnexpectedErrors.log(servletRequest, ex);
        }
        // headers carry Allow (405) and Accept (415)
        return json(status, headers, ApiErrorResponse.of(status, servletRequest.getRequestURI(), servletRequest));
    }

    private ResponseEntity<Object> error(ErrorCode code, String message, HttpServletRequest request) {
        return json(code.status(), new HttpHeaders(), ApiErrorResponse.of(code, message, request));
    }

    // The explicit content type keeps the body JSON whatever the Accept header says
    private ResponseEntity<Object> json(HttpStatus status, HttpHeaders headers, ApiErrorResponse body) {
        return ResponseEntity.status(status)
                .headers(headers)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    private HttpServletRequest servletRequest(WebRequest request) {
        return ((ServletWebRequest) request).getRequest();
    }
}
