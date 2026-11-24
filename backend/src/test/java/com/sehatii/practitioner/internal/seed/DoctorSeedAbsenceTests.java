package com.sehatii.practitioner.internal.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.DatabaseTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/**
 * T-2245's second part (S9-23 A; S9-21 A's "dev and demo only"): where {@code sehatii.seed.enabled} is absent, here
 * the test profile alone, neither the seed nor its runner exists. The first part is in {@link DoctorSeedTests}.
 */
class DoctorSeedAbsenceTests extends DatabaseTestBase {

    @Autowired
    ApplicationContext context;

    @Test
    void t2245_theRunnerIsAbsentWithoutTheProperty() {
        assertThat(context.getEnvironment().getProperty("sehatii.seed.enabled")).isNull();
        assertThat(context.getBeanNamesForType(DoctorSeedRunner.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DoctorSeed.class)).isEmpty();
    }
}
