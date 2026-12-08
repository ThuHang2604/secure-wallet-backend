package com.ewallet.exception;

/** Failed login. One fixed message, so the response never says which part was wrong. */
public class InvalidCredentialsException extends RuntimeException {
    public InvalidCredentialsException() {
        super("Invalid credentials");
    }
}
