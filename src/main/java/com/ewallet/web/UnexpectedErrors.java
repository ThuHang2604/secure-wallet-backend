package com.ewallet.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;

public final class UnexpectedErrors {

    private static final Logger log = LoggerFactory.getLogger(UnexpectedErrors.class);

    private UnexpectedErrors() {
    }

    /** Logs exception types and stack frames only: exception messages can contain user data. */
    public static void log(HttpServletRequest request, Throwable error) {
        StringBuilder trace = new StringBuilder();
        int depth = 0;
        for (Throwable cause = error; cause != null && depth < 10; cause = cause.getCause(), depth++) {
            trace.append(depth == 0 ? "\n" : "\nCaused by: ").append(cause.getClass().getName());
            for (StackTraceElement frame : cause.getStackTrace()) {
                trace.append("\n\tat ").append(frame);
            }
        }
        log.error("Unexpected error on {} {}{}", request.getMethod(), request.getRequestURI(), trace);
    }
}
