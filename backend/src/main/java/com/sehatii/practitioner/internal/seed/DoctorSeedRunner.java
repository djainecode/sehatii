package com.sehatii.practitioner.internal.seed;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Runs the doctor seed at startup (S9-21 A; seed guide 0.3, section 6.2), after the first admin (AC-07's runner is
 * order 0), so the seeded applications have their decider. Like {@link DoctorSeed}, it exists only when
 * {@code sehatii.seed.enabled} is true: application-dev.yml and application-demo.yml set it, and no other profile
 * does, so "dev and demo only" means the property is absent everywhere else.
 */
@Component
@Order(10)
@ConditionalOnProperty(name = "sehatii.seed.enabled", havingValue = "true")
class DoctorSeedRunner implements ApplicationRunner {

    private final DoctorSeed seed;

    DoctorSeedRunner(DoctorSeed seed) {
        this.seed = seed;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        seed.seed();
    }
}
