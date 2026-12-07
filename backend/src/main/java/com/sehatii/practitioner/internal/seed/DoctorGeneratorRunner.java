package com.sehatii.practitioner.internal.seed;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Runs the seed generator's doctors at startup (slice 8's D4), after the doctor seed (order 10), whose first admin and
 * password it uses, and before scheduling's appointment generator (order 12), which needs the doctors. It exists only
 * where {@link DoctorGenerator} does.
 */
@Component
@Order(11)
@ConditionalOnProperty(prefix = "sehatii.seed", name = { "enabled", "generator.enabled" }, havingValue = "true")
class DoctorGeneratorRunner implements ApplicationRunner {

    private final DoctorGenerator generator;

    DoctorGeneratorRunner(DoctorGenerator generator) {
        this.generator = generator;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        generator.generate();
    }
}
