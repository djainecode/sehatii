package com.sehatii.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.OfferingType;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T-2104, OP-05 check 5 (migrations notes 1.3, section 8, item 6): constraint names mapped to error codes, read
 * from PostgreSQL's structured error field, not from the message text (your review of D2).
 * <ol>
 *   <li>Every constraint the table maps exists in the schema under that name.</li>
 *   <li>The fallback without the lock (your review of D2): two overlapping appointments inserted with no advisory
 *       lock, so the second one reaches the exclusion constraint. It fails with 23P01 on
 *       {@code appointment_no_overlap_ex} and maps to SLOT_TAKEN. Hibernate 7.4.5 converts it to its
 *       {@code ConstraintViolationException} with a null constraint name: the finding of D2, now shown.</li>
 *   <li>The same path over HTTP, through the global handler: 409 SLOT_TAKEN in CV-09's shape.</li>
 *   <li>A unique index through plain JDBC: {@code account_email_uq} maps to EMAIL_TAKEN.</li>
 *   <li>A constraint nobody mapped gives no code (the handler answers 500: it's a bug).</li>
 * </ol>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class ConstraintCodesTests {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppointmentRepository appointments;

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Test
    void t2104_constraintNamesMapToErrorCodes_andTheNoLockPathHits23P01AsSlotTaken() throws Exception {
        // 1. the mapped names exist
        for (String name : ConstraintCodes.all().keySet()) {
            Integer found = jdbc.queryForObject("select (select count(*) from pg_constraint where conname = ?)"
                    + " + (select count(*) from pg_indexes where indexname = ?)", Integer.class, name, name);
            assertThat(found).as("constraint or index " + name).isPositive();
        }

        long doctor = ThreadLocalRandom.current().nextLong(2_104_000, 2_105_000);
        long httpDoctor = doctor + 1_000;
        try {
            // 2. without the lock, at the repository
            Instant start = Instant.parse("2027-03-02T09:00:00Z");
            appointments.saveAndFlush(Appointment.confirmedForAccount(doctor, 1L, OfferingType.CABINET, start, 30, 1L,
                    1L, UUID.randomUUID()));
            DataIntegrityViolationException overlap = catchThrowableOfType(DataIntegrityViolationException.class,
                    () -> appointments.saveAndFlush(Appointment.confirmedForAccount(doctor, 1L, OfferingType.CABINET,
                            start.plusSeconds(10 * 60), 30, 2L, 2L, UUID.randomUUID())));
            assertThat(overlap).as("the overlapping insert is refused by the database").isNotNull();
            assertThat(ViolatedConstraint.sqlStateOf(overlap)).contains("23P01");
            assertThat(ViolatedConstraint.nameOf(overlap)).contains("appointment_no_overlap_ex");
            assertThat(ConstraintCodes.codeFor(overlap)).contains(ErrorCode.SLOT_TAKEN);
            org.hibernate.exception.ConstraintViolationException hibernate = hibernateCause(overlap);
            assertThat(hibernate).as("Hibernate converted the 23P01 to its ConstraintViolationException").isNotNull();
            assertThat(hibernate.getConstraintName())
                    .as("Hibernate 7.4.5's PostgreSQL dialect gives no constraint name for 23P01").isNull();

            // 3. over HTTP: 409 SLOT_TAKEN
            mvc.perform(post("/api/v1/me/t2104/overlap").param("doctorId", Long.toString(httpDoctor))
                            .cookie(accounts.sessionWithCsrf(accounts.create("PATIENT")))
                            .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SLOT_TAKEN"))
                    .andExpect(jsonPath("$.status").value(409));
        } finally {
            jdbc.update("delete from scheduling.appointment where doctor_id in (?, ?)", doctor, httpDoctor);
        }

        // 4. a unique index through plain JDBC (Spring's DuplicateKeyException, no Hibernate involved)
        String email = "t2104-" + UUID.randomUUID() + "@test.local";
        jdbc.update("insert into identity.account (role, email, language) values ('ADMIN', ?, 'fr')", email);
        try {
            DataIntegrityViolationException duplicate = catchThrowableOfType(DataIntegrityViolationException.class,
                    () -> jdbc.update("insert into identity.account (role, email, language) values ('ADMIN', ?, 'fr')",
                            email.toUpperCase()));
            assertThat(duplicate).isNotNull();
            assertThat(ViolatedConstraint.nameOf(duplicate)).contains("account_email_uq");
            assertThat(ConstraintCodes.codeFor(duplicate)).contains(ErrorCode.EMAIL_TAKEN);

            // 5. an unmapped constraint: no code
            DataIntegrityViolationException unmapped = catchThrowableOfType(DataIntegrityViolationException.class,
                    () -> jdbc.update("insert into identity.account (role, email, language) values ('ADMIN', ?, 'xx')",
                            "t2104-" + UUID.randomUUID() + "@test.local"));
            assertThat(unmapped).isNotNull();
            assertThat(ViolatedConstraint.nameOf(unmapped)).contains("account_language_ck");
            assertThat(ConstraintCodes.codeFor(unmapped)).isEmpty();
        } finally {
            jdbc.update("delete from identity.account where lower(email) = lower(?)", email);
        }
    }

    private static org.hibernate.exception.ConstraintViolationException hibernateCause(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException h) {
                return h;
            }
        }
        return null;
    }
}
