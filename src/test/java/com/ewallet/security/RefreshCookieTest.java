package com.ewallet.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.ewallet.config.RefreshTokenSettings;

class RefreshCookieTest {

    // For local development over plain http; the integration tests cover the default
    @Test
    void secureCanBeTurnedOffAndNothingElseChanges() {
        RefreshCookie cookie = new RefreshCookie(
                new RefreshTokenSettings(Duration.ofDays(7), Duration.ofDays(30), false));

        assertThat(cookie.holding("abc", Duration.ofMinutes(1)).split("; "))
                .doesNotContain("Secure")
                .contains("refresh_token=abc", "HttpOnly", "SameSite=Strict", "Path=/api/auth", "Max-Age=60");
    }
}
