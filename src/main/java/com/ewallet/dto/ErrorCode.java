package com.ewallet.dto;

import org.springframework.http.HttpStatus;

/**
 * Every value {@code code} can take. Clients depend on these names: add new ones, but do not rename
 * or reuse existing ones.
 */
public enum ErrorCode {

    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "A field is invalid; the message lists the problems"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The body is missing or not valid JSON"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "The request cannot be processed"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Wrong email or password at login (or the account is disabled), or wrong current password"),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "The token is missing, invalid or expired, or the account is disabled"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "The account's role, or the browser origin, is not allowed to do this"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "No such resource"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "The path does not support this HTTP method"),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "No response in the requested format"),
    CONFLICT(HttpStatus.CONFLICT, "The username or email is already taken"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Send the body as application/json"),
    PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "The body is larger than any request needs"),
    IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT, "The Idempotency-Key was already used for a different request"),
    WALLET_LOCKED(HttpStatus.UNPROCESSABLE_ENTITY, "A wallet involved is locked"),
    LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_ENTITY, "The amount is over the limit for one transaction"),
    DAILY_LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_ENTITY, "The amount would pass the daily limit"),
    INSUFFICIENT_FUNDS(HttpStatus.UNPROCESSABLE_ENTITY, "The balance is too low"),
    RECIPIENT_NOT_FOUND(HttpStatus.UNPROCESSABLE_ENTITY, "No user can receive money under that username"),
    SAME_WALLET(HttpStatus.UNPROCESSABLE_ENTITY, "The sender and the recipient are the same"),
    CURRENCY_MISMATCH(HttpStatus.UNPROCESSABLE_ENTITY, "The wallets use different currencies"),
    ADMIN_TARGET(HttpStatus.UNPROCESSABLE_ENTITY, "Admin accounts and their wallets cannot be locked or unlocked"),
    STATE_UNCHANGED(HttpStatus.CONFLICT, "The account or wallet is already in the requested state"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests; wait the seconds in Retry-After"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error; quote the requestId when reporting it");

    private final HttpStatus status;
    private final String meaning;

    ErrorCode(HttpStatus status, String meaning) {
        this.status = status;
        this.meaning = meaning;
    }

    public HttpStatus status() {
        return status;
    }

    public String meaning() {
        return meaning;
    }

    /** For errors raised by the framework, where only the status is known. */
    static ErrorCode forStatus(HttpStatus status) {
        return switch (status) {
            case UNAUTHORIZED -> UNAUTHENTICATED;
            case FORBIDDEN -> ACCESS_DENIED;
            case NOT_FOUND -> NOT_FOUND;
            case METHOD_NOT_ALLOWED -> METHOD_NOT_ALLOWED;
            case NOT_ACCEPTABLE -> NOT_ACCEPTABLE;
            case UNSUPPORTED_MEDIA_TYPE -> UNSUPPORTED_MEDIA_TYPE;
            default -> status.is4xxClientError() ? BAD_REQUEST : INTERNAL_ERROR;
        };
    }
}
