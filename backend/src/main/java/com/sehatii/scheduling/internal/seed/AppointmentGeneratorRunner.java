package com.sehatii.scheduling.internal.seed;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Runs the seed generator's patients and appointments at startup (slice 8's D4), after practitioner's generated
 * doctors (order 11). It exists only where {@link AppointmentGenerator} does.
 */
@Component
@Order(12)
@ConditionalOnProperty(prefix = "sehatii.seed", name = { "enabled", "generator.enabled" }, havingValue = "true")
class AppointmentGeneratorRunner implements ApplicationRunner {

    private final AppointmentGenerator generator;

    AppointmentGeneratorRunner(AppointmentGenerator generator) {
        this.generator = generator;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        generator.generate();
    }
}
