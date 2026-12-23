package com.ewallet.config;

import java.util.List;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/** Stops a production start that is missing a setting, before anything connects or listens. */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class ProductionChecks {

    private static final List<String> REQUIRED = List.of("DB_URL", "DB_PASSWORD", "DB_APP_PASSWORD", "JWT_SECRET",
            "PROXY_SECRET");

    // Static and a post-processor, so it runs before any other bean is created
    @Bean
    static BeanFactoryPostProcessor productionSettingsCheck(Environment environment) {
        return beanFactory -> check(environment);
    }

    // The messages name settings and never quote their values
    private static void check(Environment environment) {
        List<String> missing = REQUIRED.stream()
                .filter(name -> environment.getProperty(name, "").isBlank())
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("The prod profile requires " + String.join(", ", missing));
        }
        // Flyway connects with the URL alone, and this keeps row values out of logged errors
        if (!environment.getProperty("DB_URL", "").contains("logServerErrorDetail=false")) {
            throw new IllegalStateException("DB_URL must include the parameter logServerErrorDetail=false");
        }
        // application-prod.properties sets this, but an environment variable would override the file
        if (!Binder.get(environment).bind("app.refresh-token.cookie-secure", Boolean.class).orElse(false)) {
            throw new IllegalStateException("The refresh token cookie must be Secure in the prod profile");
        }
        // The property rather than ADMIN_PASSWORD, so that the test configuration can blank it.
        // Unset is fine: the admin account is optional
        String adminPassword = environment.getProperty("app.admin.password", "");
        if (!adminPassword.isBlank() && adminPassword.length() < 16) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least 16 characters in the prod profile");
        }
    }
}
