package com.ewallet.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** How often the endpoints worth abusing may be called. A missing limit stops startup. */
@ConfigurationProperties("app.rate-limit")
@Validated
public record RateLimitSettings(
        @NotNull @Valid Limit loginPerIp,
        // Per email and IP together, so that nobody can lock another person out
        @NotNull @Valid Limit loginPerAccount,
        @NotNull @Valid Limit registerPerIp,
        @NotNull @Valid Limit refreshPerIp,
        @NotNull @Valid Limit transferPerUser,
        @NotNull @Valid Limit passwordChangePerUser) {

    /** A burst of up to {@code requests}, regained evenly over {@code window}. */
    public record Limit(@Positive int requests, @NotNull Duration window) {

        @AssertTrue(message = "A rate limit window must be positive")
        public boolean isWindowPositive() {
            return window == null || window.isPositive();
        }
    }
}
