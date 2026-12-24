package com.ewallet.config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Limits in whole dong. A missing or non-positive one stops startup. */
@ConfigurationProperties("app.limits")
@Validated
public record MoneyLimits(
        @Positive long topUpMax,
        @Positive long topUpDailyMax,
        @Positive long transferMax,
        @Positive long transferDailyMax,
        // Whose midnight starts a new day for daily limits
        @NotNull ZoneId dayZone) {

    /** When the day that {@code now} falls in began, for adding up what a daily limit counts. */
    public Instant startOfDay(Instant now) {
        return LocalDate.ofInstant(now, dayZone).atStartOfDay(dayZone).toInstant();
    }
}
