package com.ewallet.exception;

import java.time.Duration;

public class RateLimitedException extends RuntimeException {

    public static final String MESSAGE = "Too many requests, try again later";

    private final Duration retryAfter;

    public RateLimitedException(Duration retryAfter) {
        super(MESSAGE);
        this.retryAfter = retryAfter;
    }

    /** For the Retry-After header: whole seconds, rounded up so that waiting that long is enough. */
    public static String retryAfterSeconds(Duration wait) {
        return String.valueOf(Math.max(1, wait.plusNanos(999_999_999).toSeconds()));
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }
}
