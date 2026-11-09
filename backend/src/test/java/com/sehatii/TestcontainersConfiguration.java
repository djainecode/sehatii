package com.sehatii;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The PostgreSQL 17 container for the automated tests (log 16.11; test plan 1.1, section 5), in the shape
 * Initializr generates for Boot 4 and Testcontainers 2 (TC-16): the class of the new package
 * {@code org.testcontainers.postgresql}, wired by {@code @ServiceConnection}. One container per test context;
 * the test setup of D6 turns this into the shared base classes of test plan 1.1 (one container per run).
 * Public since D2, so the tests of other packages (T-2103, T-3100) can import it.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    public PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
    }
}
