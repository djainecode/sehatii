package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.identity.internal.domain.RefreshToken;
import com.sehatii.identity.internal.persistence.RefreshTokenRepository;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.OfferingType;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.EntityType;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * T-2101, OP-05 check 2 (migrations notes 1.3, section 8, item 3; work-plan 1.2's step 7 risk order, item 2;
 * guide section 8): Hibernate 7.4.5's {@code validate} across the schemas, on sample entities, one per mapping
 * pattern, not all 40 tables (P-15). The context only starts if {@code validate} passes, so starting it is the
 * check. The round trips then show the mappings also read and write what the columns hold, which {@code validate}
 * alone doesn't prove. Each slice runs {@code validate} on its own entities as they arrive.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class HibernateValidateTests {

    @Autowired
    Environment env;

    @Autowired
    EntityManagerFactory emf;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RefreshTokenRepository refreshTokens;

    @Autowired
    AppointmentRepository appointments;

    @Test
    void t2101_hibernateValidatesTheSampleEntitiesAcrossSchemas() {
        // validate is the mode, and the context started under it
        assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");

        // the samples are mapped, in two schemas
        Set<String> entities = emf.getMetamodel().getEntities().stream().map(EntityType::getName)
                .collect(Collectors.toSet());
        assertThat(entities).contains("Appointment", "RefreshToken", "Account");
        Map<String, String> schemas = Map.of(
                "Appointment", Appointment.class.getAnnotation(Table.class).schema(),
                "RefreshToken", RefreshToken.class.getAnnotation(Table.class).schema());
        assertThat(schemas).containsEntry("Appointment", "scheduling").containsEntry("RefreshToken", "identity");

        String email = "t2101-" + UUID.randomUUID() + "@test.local";
        Long accountId = null;
        Long tokenId = null;
        Long appointmentId = null;
        try {
            // bytea hash and identity key (identity schema)
            accountId = jdbc.queryForObject(
                    "insert into identity.account (role, email, language) values ('ADMIN', ?, 'fr') returning id",
                    Long.class, email);
            byte[] hash = new byte[32];
            for (int i = 0; i < hash.length; i++) {
                hash[i] = (byte) (i * 7 + 1);
            }
            RefreshToken token = refreshTokens.saveAndFlush(new RefreshToken(accountId, hash, UUID.randomUUID(),
                    Instant.parse("2026-12-25T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z")));
            tokenId = token.getId();
            assertThat(tokenId).isNotNull();
            assertThat(jdbc.queryForObject("select octet_length(token_hash) from identity.refresh_token where id = ?",
                    Integer.class, tokenId)).isEqualTo(32);
            assertThat(refreshTokens.findByTokenHash(hash)).get()
                    .satisfies(t -> assertThat(t.getTokenHash()).isEqualTo(hash));

            // varchar-plus-CHECK enums, start and end without the range, version, identity key (scheduling schema)
            Instant start = Instant.parse("2027-02-01T09:00:00Z");
            Appointment saved = appointments.saveAndFlush(Appointment.confirmedForAccount(2101L, 1L,
                    OfferingType.CABINET, start, 30, 1L, accountId, UUID.randomUUID()));
            appointmentId = saved.getId();
            Map<String, Object> row = jdbc.queryForMap(
                    "select status, origin, offering_type, version,"
                            + " extract(epoch from end_at - start_at)::int as seconds"
                            + " from scheduling.appointment where id = ?", appointmentId);
            assertThat(row.get("status")).isEqualTo("CONFIRMED");
            assertThat(row.get("origin")).isEqualTo("ACCOUNT");
            assertThat(row.get("offering_type")).isEqualTo("CABINET");
            assertThat(row.get("version")).isEqualTo(0);
            assertThat(row.get("seconds")).isEqualTo(30 * 60);
            Appointment reloaded = appointments.findById(appointmentId).orElseThrow();
            assertThat(reloaded.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(reloaded.getStartAt()).isEqualTo(start);
            assertThat(reloaded.getEndAt()).isEqualTo(start.plusSeconds(30 * 60));
        } finally {
            if (appointmentId != null) {
                jdbc.update("delete from scheduling.appointment where id = ?", appointmentId);
            }
            if (tokenId != null) {
                jdbc.update("delete from identity.refresh_token where id = ?", tokenId);
            }
            if (accountId != null) {
                jdbc.update("delete from identity.account where id = ?", accountId);
            }
        }
    }
}
