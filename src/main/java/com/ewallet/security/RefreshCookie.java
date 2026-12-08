package com.ewallet.security;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.ewallet.config.RefreshTokenSettings;

import lombok.RequiredArgsConstructor;

/** The cookie that carries the refresh token: unreadable to scripts and sent to /api/auth only. */
@Component
@RequiredArgsConstructor
public class RefreshCookie {

    public static final String NAME = "refresh_token";

    private final RefreshTokenSettings settings;

    public String holding(String token, Duration lifetime) {
        return build(token, lifetime);
    }

    /** Tells the browser to drop the cookie. */
    public String cleared() {
        return build("", Duration.ZERO);
    }

    private String build(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(settings.cookieSecure())
                .sameSite("Strict")
                .path("/api/auth")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
