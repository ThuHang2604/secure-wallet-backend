package com.ewallet.exception;

import com.ewallet.dto.ErrorCode;

/** A request refused by a business rule; the code decides the status. */
public class ApiException extends RuntimeException {
    private final ErrorCode code;

    public ApiException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
