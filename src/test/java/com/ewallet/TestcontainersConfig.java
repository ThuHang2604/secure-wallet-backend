package com.ewallet;

import java.nio.file.Path;

import org.springframework.boot.autoconfigure.flyway.FlywayConnectionDetails;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Gives tests their own PostgreSQL, so they do not need the local database. As in a real run, Flyway
 * migrates as the owner and the application connects as the unprivileged role.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfig {

    private static final String APP_PASSWORD = "test-only-app-password";

    // The script docker compose runs. Maven runs tests from target/ and sets basedir
    private static final Path ROLE_SCRIPT =
            Path.of(System.getProperty("basedir", ""), "docker", "db", "create-app-role.sh");

    static PostgreSQLContainer<?> newPostgres() {
        return new PostgreSQLContainer<>("postgres:16")
                .withEnv("APP_DB_PASSWORD", APP_PASSWORD)
                .withCopyFileToContainer(MountableFile.forHostPath(ROLE_SCRIPT, 0755),
                        "/docker-entrypoint-initdb.d/create-app-role.sh");
    }

    /** For setting up and inspecting what the application's own role is not allowed to touch. */
    static JdbcTemplate ownerJdbc(PostgreSQLContainer<?> postgres) {
        return new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    }

    @Bean
    PostgreSQLContainer<?> postgres() {
        return newPostgres();
    }

    // Connection details rather than @ServiceConnection, which would connect the application as the
    // owner too. Beans, so they are in place even for what the web server creates while starting
    @Bean
    JdbcConnectionDetails applicationConnection(PostgreSQLContainer<?> postgres) {
        return new JdbcConnectionDetails() {
            @Override
            public String getJdbcUrl() {
                return postgres.getJdbcUrl();
            }

            @Override
            public String getUsername() {
                return "ewallet_app";
            }

            @Override
            public String getPassword() {
                return APP_PASSWORD;
            }
        };
    }

    @Bean
    FlywayConnectionDetails migrationConnection(PostgreSQLContainer<?> postgres) {
        return new FlywayConnectionDetails() {
            @Override
            public String getJdbcUrl() {
                return postgres.getJdbcUrl();
            }

            @Override
            public String getUsername() {
                return postgres.getUsername();
            }

            @Override
            public String getPassword() {
                return postgres.getPassword();
            }
        };
    }
}
