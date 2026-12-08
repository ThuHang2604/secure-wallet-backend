package com.ewallet.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ewallet.config.RateLimitSettings.Limit;
import com.ewallet.exception.RateLimitedException;

class RateLimiterTest {

    private static final Limit THREE_A_MINUTE = new Limit(3, Duration.ofMinutes(1));

    private final Clock clock = mock(Clock.class);
    private final RateLimiter limiter = new RateLimiter(clock, 2);
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    void startTheClock() {
        when(clock.instant()).thenAnswer(call -> now);
    }

    @Test
    void allowsABurstThenSaysHowLongToWait() {
        takeAll("a");

        assertThat(limiter.tryAcquire("a", THREE_A_MINUTE)).contains(Duration.ofSeconds(20));
        wait(5);
        assertThat(limiter.tryAcquire("a", THREE_A_MINUTE)).contains(Duration.ofSeconds(15));
    }

    @Test
    void regainsRequestsOneAtATime() {
        takeAll("a");

        wait(20);

        assertThat(limiter.tryAcquire("a", THREE_A_MINUTE)).isEmpty();
        assertThat(limiter.tryAcquire("a", THREE_A_MINUTE)).isPresent();
    }

    @Test
    void aQuietPeriodNeverEarnsMoreThanTheBurst() {
        takeAll("a");

        wait(3600);

        takeAll("a");
        assertThat(limiter.tryAcquire("a", THREE_A_MINUTE)).isPresent();
    }

    @Test
    void bucketsAreSeparateAndTheirNumberIsBounded() {
        takeAll("a");
        takeAll("b");
        assertThat(limiter.tryAcquire("b", THREE_A_MINUTE)).isPresent();

        takeAll("c"); // room for two, so "a", the least recently used, is forgotten

        assertThat(limiter.tryAcquire("b", THREE_A_MINUTE)).isPresent();
        assertThat(limiter.tryAcquire("a", THREE_A_MINUTE)).isEmpty();
    }

    @Test
    void retryAfterIsWholeSecondsRoundedUp() {
        assertThat(RateLimitedException.retryAfterSeconds(Duration.ofMillis(1))).isEqualTo("1");
        assertThat(RateLimitedException.retryAfterSeconds(Duration.ofSeconds(20))).isEqualTo("20");
        assertThat(RateLimitedException.retryAfterSeconds(Duration.ofMillis(20_001))).isEqualTo("21");
    }

    @Test
    void ipv6AddressesAreCountedByNetwork() {
        assertThat(RateLimiter.network("2001:db8:1:2::1"))
                .isEqualTo(RateLimiter.network("2001:db8:1:2:ffff:ffff:ffff:ffff"))
                .isNotEqualTo(RateLimiter.network("2001:db8:1:3::1"));
        assertThat(RateLimiter.network("203.0.113.7")).isEqualTo("203.0.113.7");
    }

    private void takeAll(String bucket) {
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire(bucket, THREE_A_MINUTE)).isEmpty();
        }
    }

    private void wait(int seconds) {
        now = now.plusSeconds(seconds);
    }
}
