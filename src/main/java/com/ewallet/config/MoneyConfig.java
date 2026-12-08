package com.ewallet.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ MoneyLimits.class, RefreshTokenSettings.class, RateLimitSettings.class })
public class MoneyConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
