package com.sehatii.practitioner;

import java.util.List;

/**
 * The seed generator's doctors (FR-SEED-02; S9-37 A; slice 8's D4), for scheduling's appointment generator, which
 * fills their agendas. It exists only where the generator runs ({@code sehatii.seed.enabled} and
 * {@code sehatii.seed.generator.enabled} both true: the demo profile, or the dev profile with
 * SEHATII_SEED_GENERATOR_ENABLED=true). Not among class diagrams 1.2's interfaces (a CN-9 line).
 */
public interface GeneratedDoctors {

    /** The generated doctors that exist, as profile ids, in the generator's order. */
    List<Long> doctorIds();
}
