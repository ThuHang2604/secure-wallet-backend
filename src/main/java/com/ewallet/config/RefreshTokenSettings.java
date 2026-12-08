package com.ewallet.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

@ConfigurationProperties("app.refresh-token")
@Validated
public record RefreshTokenSettings(
        // How long a session survives without being refreshed
        @NotNull Duration ttl,
        // How long it can last in total before the password is needed again
        @NotNull Duration maxSession,
        // Boolean, not boolean: an empty value must stop startup rather than mean false
        @NotNull Boolean cookieSecure) {

    @AssertTrue(message = "app.refresh-token.ttl and max-session must be positive")
    public boolean isLifetimePositive() {
        return (ttl == null || ttl.isPositive()) && (maxSession == null || maxSession.isPositive());
    }
}
