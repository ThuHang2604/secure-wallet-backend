package com.ewallet.entity;

public enum AuditAction {
    REGISTER,
    LOGIN,
    TOP_UP,
    TRANSFER,
    LOGOUT,
    /** A used refresh token was presented again. */
    REFRESH_REUSE,
    PASSWORD_CHANGE
}
