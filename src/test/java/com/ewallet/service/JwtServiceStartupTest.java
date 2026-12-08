package com.ewallet.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class JwtServiceStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // As in a Spring Boot application, so that "15m" converts to a Duration
            .withInitializer(context -> context.getBeanFactory()
                    .setConversionService(ApplicationConversionService.getSharedInstance()))
            .withPropertyValues("jwt.issuer=issuer", "jwt.audience=audience", "jwt.access-token-ttl=15m")
            .withBean(JwtService.class);

    @Test
    void startupFailsWhenTheSecretIsShorterThan32Bytes() {
        String secret = "s".repeat(31);
        runner.withPropertyValues("jwt.secret=" + secret).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasStackTraceContaining("JWT_SECRET must be at least 32 bytes")
                    .satisfies(failure -> assertThat(failure.toString()).doesNotContain(secret));
        });
    }

    @Test
    void thirtyTwoBytesIsEnough() {
        runner.withPropertyValues("jwt.secret=" + "s".repeat(32))
                .run(context -> assertThat(context).hasNotFailed());
        // 16 characters, 32 bytes
        runner.withPropertyValues("jwt.secret=" + "é".repeat(16))
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void tokenLifetimeIsConfigurable() {
        runner.withPropertyValues("jwt.secret=" + "s".repeat(32), "jwt.access-token-ttl=2h").run(context -> {
            JwtService service = context.getBean(JwtService.class);
            Instant expiry = service.extractExpiration(service.generateToken("a@example.com", UUID.randomUUID())).toInstant();
            assertThat(Duration.between(Instant.now(), expiry))
                    .isBetween(Duration.ofMinutes(119), Duration.ofHours(2));
        });
    }
}
