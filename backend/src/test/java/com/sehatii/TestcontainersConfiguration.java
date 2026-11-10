package com.sehatii;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The one PostgreSQL 17 container of a test run (log 16.11; test plan 1.1, section 5: "one PostgreSQL container
 * shared per test run, with each test cleaning its own rows"; S7-24 and S7-25, PROPOSAL, recommended A; guide
 * section 28).
 *
 * <p>Until D5 this class declared the container as a {@code @Bean} with {@code @ServiceConnection}, the shape
 * Initializr generates (TC-16). That gave one container per Spring test context: Spring Boot 4.1.1's
 * {@code TestcontainersLifecycleBeanPostProcessor} stops a container bean when its context closes, so a bean can't
 * be shared between contexts. Now the container is a static singleton, started once on first use and stopped by
 * Testcontainers' Ryuk when the test JVM exits, and every context that imports this class points its datasource at
 * it through a {@link DynamicPropertyRegistrar} bean (Spring Framework 6.2 and later; every test context of Spring
 * Framework 7.0.9 runs these beans before the datasource is created). The class of the new package
 * {@code org.testcontainers.postgresql} stays (TC-16).
 *
 * <p>Tests don't import this class themselves: they extend {@link DatabaseTestBase} or {@link WebTestBase}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    /** The container of this test run, started the first time a context needs it. */
    public static PostgreSQLContainer postgres() {
        return Holder.POSTGRES;
    }

    @Bean
    DynamicPropertyRegistrar postgresProperties() {
        return registry -> {
            registry.add("spring.datasource.url", () -> postgres().getJdbcUrl());
            registry.add("spring.datasource.username", () -> postgres().getUsername());
            registry.add("spring.datasource.password", () -> postgres().getPassword());
        };
    }

    /** Lazy holder: the container starts when the first context reads it, once per JVM (one surefire fork). */
    private static final class Holder {

        static final PostgreSQLContainer POSTGRES = start();

        private static PostgreSQLContainer start() {
            PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
            container.start();
            return container;
        }
    }
}
