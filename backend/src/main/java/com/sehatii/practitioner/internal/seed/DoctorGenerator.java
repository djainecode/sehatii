package com.sehatii.practitioner.internal.seed;

import com.sehatii.identity.DoctorAccounts.SeededDoctorAccount;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.practitioner.GeneratedDoctors;
import com.sehatii.practitioner.internal.seed.GeneratorData.Generated;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The seed generator's doctors (FR-SEED-02; S9-37 A; slice 8's D4). It exists only when {@code sehatii.seed.enabled}
 * and {@code sehatii.seed.generator.enabled} are both true: application-demo.yml sets both, application-dev.yml sets
 * the second from SEHATII_SEED_GENERATOR_ENABLED (false by default), and no other profile sets either.
 *
 * <p>It works as the doctor seed does, and through it ({@link DoctorSeed#write}): for each of
 * {@link GeneratorData#doctors()} whose profile is missing (by licence key), one transaction writes the account through
 * identity (IF-02, with the seed's password) and every practitioner row; a doctor that exists is never changed. Then, at
 * every start, one transaction publishes EV-09 for each generated doctor that exists, so scheduling's snapshots and
 * search's entries follow. Scheduling's appointment generator fills their agendas afterwards, through
 * {@link GeneratedDoctors}.
 *
 * <p>The log holds counts and, per created doctor, the fake name and ids, never an email, a phone or the password.
 */
@Component
@ConditionalOnProperty(prefix = "sehatii.seed", name = { "enabled", "generator.enabled" }, havingValue = "true")
class DoctorGenerator implements GeneratedDoctors {

    private static final Logger log = LoggerFactory.getLogger(DoctorGenerator.class);

    /** What one run did. */
    record Run(int created, int adopted, int refused, int existing, int announced) {
    }

    private final DoctorSeed seed;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;

    DoctorGenerator(DoctorSeed seed, JdbcTemplate jdbc, ApplicationEventPublisher events,
            PlatformTransactionManager transactions) {
        this.seed = seed;
        this.jdbc = jdbc;
        this.events = events;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** Writes the missing generated doctors, then publishes EV-09 for every generated doctor that exists. */
    Run generate() {
        List<Generated> missing = GeneratorData.doctors().stream()
                .filter(g -> seed.profileOf(g.doctor()).isEmpty()).toList();
        int created = 0;
        int adopted = 0;
        int refused = 0;
        if (!missing.isEmpty()) {
            seed.checkPassword();
            long adminId = seed.deciderId();
            for (Generated g : missing) {
                SeededDoctorAccount.Outcome outcome = transaction.execute(status ->
                        seed.write(g.doctor(), g.policies(), adminId));
                switch (outcome) {
                    case CREATED -> created++;
                    case ADOPTED -> adopted++;
                    case REFUSED -> refused++;
                }
            }
        }
        int announced = announce();
        Run run = new Run(created, adopted, refused, GeneratorData.COUNT - missing.size(), announced);
        log.info("Seed generator: {} doctors: {} created, {} adopted, {} refused, {} already there; EV-09 published"
                + " for {}", GeneratorData.COUNT, run.created(), run.adopted(), run.refused(), run.existing(),
                run.announced());
        return run;
    }

    /** EV-09 for each generated doctor that exists, all in one transaction. The number published. */
    private int announce() {
        Integer published = transaction.execute(status -> {
            int n = 0;
            for (Generated g : GeneratorData.doctors()) {
                Optional<long[]> profile = seed.profileOf(g.doctor());
                if (profile.isPresent()) {
                    events.publishEvent(new DoctorApproved(profile.get()[0], profile.get()[1]));
                    n++;
                }
            }
            return n;
        });
        return published == null ? 0 : published;
    }

    @Override
    public List<Long> doctorIds() {
        return jdbc.queryForList("select id from practitioner.doctor_profile where licence_key like ? order by"
                + " licence_key", Long.class, GeneratorData.LICENCE_KEY_PREFIX + "%");
    }
}
