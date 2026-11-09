package com.sehatii.shared.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The one source of time for the application (IF-19; S7-16). Spring Modulith's event publication registry uses a
 * {@code java.time.Clock} bean when there is one (EventPublicationConfiguration in 2.1.1), so publication dates and
 * our own "now" come from the same clock, and a test that replaces this bean moves both.
 */
@Configuration(proxyBeanMethods = false)
class TimeConfiguration {

    @Bean
    java.time.Clock systemUtcClock() {
        return java.time.Clock.systemUTC();
    }
}
