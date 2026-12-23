package com.ewallet.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ProductionChecksTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("spring.profiles.active=prod",
                    "DB_URL=jdbc:postgresql://db/ewallet?logServerErrorDetail=false",
                    "DB_PASSWORD=owner-secret",
                    "DB_APP_PASSWORD=app-secret",
                    "JWT_SECRET=signing-secret",
                    "PROXY_SECRET=proxy-secret",
                    "app.refresh-token.cookie-secure=true")
            .withUserConfiguration(ProductionChecks.class);

    @Test
    void startsWhenEverythingIsSet() {
        runner.run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void startupFailsWithoutEachRequiredSetting() {
        // Empty rather than absent, so that a variable on this machine cannot fill it in
        for (String name : new String[] { "DB_URL", "DB_PASSWORD", "DB_APP_PASSWORD", "JWT_SECRET",
                "PROXY_SECRET" }) {
            runner.withPropertyValues(name + "=").run(context -> assertThat(context).getFailure()
                    .hasStackTraceContaining("The prod profile requires " + name));
        }
    }

    @Test
    void startupFailsWhenDatabaseErrorsCouldQuoteRows() {
        runner.withPropertyValues("DB_URL=jdbc:postgresql://db/ewallet").run(context -> assertThat(context)
                .getFailure().hasStackTraceContaining("logServerErrorDetail=false"));
    }

    @Test
    void startupFailsWhenTheRefreshCookieIsNotSecure() {
        runner.withPropertyValues("app.refresh-token.cookie-secure=false").run(context -> assertThat(context)
                .getFailure().hasStackTraceContaining("must be Secure"));
    }

    @Test
    void startupFailsWithAShortAdminPassword() {
        String shortPassword = "fifteen-chars-x"; // 15 characters
        runner.withPropertyValues("app.admin.password=" + shortPassword).run(context -> {
            assertThat(context).getFailure().hasStackTraceContaining("ADMIN_PASSWORD must be at least 16");
            assertThat(context).getFailure().satisfies(
                    failure -> assertThat(stackTrace(failure)).doesNotContain(shortPassword));
        });
    }

    @Test
    void startsWithA16CharacterAdminPasswordOrNone() {
        runner.withPropertyValues("app.admin.password=sixteen-chars-xx")
                .run(context -> assertThat(context).hasNotFailed());
        runner.withPropertyValues("app.admin.password=").run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void nothingIsRequiredOutsideProd() {
        runner.withPropertyValues("spring.profiles.active=dev", "JWT_SECRET=")
                .run(context -> assertThat(context).hasNotFailed());
    }

    private static String stackTrace(Throwable failure) {
        StringWriter text = new StringWriter();
        failure.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
