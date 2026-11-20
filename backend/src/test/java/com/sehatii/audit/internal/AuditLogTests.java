package com.sehatii.audit.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sehatii.DatabaseTestBase;
import com.sehatii.audit.Actor;
import com.sehatii.audit.AuditCodes;
import com.sehatii.audit.AuditLog;
import com.sehatii.shared.ViolatedConstraint;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * T-2110, "audit entries through IF-16 commit with their action" (module map 1.2; sequences 1.1, section 1; log
 * 11.3; FR-AUD-01, FR-AUD-02; V008): an entry written inside a transaction commits with it and disappears with its
 * rollback; written outside any transaction, it commits on its own (a failed login); the actor's id never goes
 * without its role ({@code audit_entry_role_pair_ck}, in the record and in the table); the summary and the IP are cut
 * to their columns. Each test deletes its rows by the entity id it made up.
 */
class AuditLogTests extends DatabaseTestBase {

    @Autowired
    AuditLog audit;

    @Autowired
    PlatformTransactionManager transactions;

    private final String entityId = "t2110-" + UUID.randomUUID().toString().substring(0, 12);

    @AfterEach
    void deleteRows() {
        jdbc.update("delete from audit.audit_entry where entity_id = ?", entityId);
    }

    @Test
    void t2110_anEntryCommitsWithItsActionsTransaction() {
        Instant before = Instant.now().minusSeconds(1);
        new TransactionTemplate(transactions).executeWithoutResult(status -> audit.record(
                Actor.account(77L, "someone@test.local", "DOCTOR"), AuditCodes.POLICY_CHANGED, AuditCodes.DOCTOR,
                entityId, "Cancellation window changed", "203.0.113.7"));

        Map<String, Object> row = jdbc.queryForMap("select * from audit.audit_entry where entity_id = ?", entityId);
        assertThat(((Number) row.get("actor_account_id")).longValue()).isEqualTo(77L);
        assertThat(row.get("actor_email")).isEqualTo("someone@test.local");
        assertThat(row.get("actor_role")).isEqualTo("DOCTOR");
        assertThat(row.get("action")).isEqualTo("POLICY_CHANGED");
        assertThat(row.get("entity_type")).isEqualTo("DOCTOR");
        assertThat(row.get("summary")).isEqualTo("Cancellation window changed");
        assertThat(row.get("ip")).isEqualTo("203.0.113.7");
        Instant at = ((OffsetDateTime) jdbc.queryForObject("select at from audit.audit_entry where entity_id = ?",
                OffsetDateTime.class, entityId)).toInstant();
        assertThat(at).as("IF-19's now").isBetween(before, Instant.now().plus(Duration.ofSeconds(1)));
    }

    @Test
    void t2110_anEntryDisappearsWithItsActionsRollback() {
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            audit.record(Actor.nobody(), AuditCodes.REFERENCE_DATA_CHANGED, AuditCodes.REFERENCE_ENTRY, entityId,
                    "Specialty renamed", null);
            throw new IllegalStateException("the action failed after its audit call");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(count()).as("rolled back with the action").isZero();

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            audit.record(Actor.nobody(), AuditCodes.REFERENCE_DATA_CHANGED, AuditCodes.REFERENCE_ENTRY, entityId,
                    "Specialty renamed", null);
            status.setRollbackOnly();
        });
        assertThat(count()).isZero();
    }

    @Test
    void t2110_withNoTransactionOpen_anEntryCommitsOnItsOwn() {
        audit.record(Actor.typedEmail(" Nobody@Test.local "), AuditCodes.LOGIN_FAILED, AuditCodes.ACCOUNT, entityId,
                "Login by email failed: unknown account", "198.51.100.4");
        Map<String, Object> row = jdbc.queryForMap("select * from audit.audit_entry where entity_id = ?", entityId);
        assertThat(row.get("actor_account_id")).isNull();
        assertThat(row.get("actor_role")).isNull();
        assertThat(row.get("actor_email")).isEqualTo("nobody@test.local");
    }

    @Test
    void t2110_anActorIdNeverGoesWithoutItsRole_inTheRecordOrInTheTable() {
        assertThatThrownBy(() -> new Actor(5L, "x@test.local", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Actor(5L, "x@test.local", "GUEST")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> jdbc.update("insert into audit.audit_entry (at, actor_account_id, action, entity_type,"
                + " entity_id, summary) values (now(), 5, 'LOGIN_FAILED', 'ACCOUNT', ?, 'x')", entityId))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, e -> assertThat(
                        ViolatedConstraint.nameOf(e)).contains("audit_entry_role_pair_ck"));
    }

    @Test
    void t2110_theSummaryAndTheIpAreCutToTheirColumns_andTheCodesAreChecked() {
        audit.record(Actor.nobody(), AuditCodes.ACCOUNT_SUSPENDED, AuditCodes.ACCOUNT, entityId,
                "Reason: " + "r".repeat(600), "2001:db8:0:0:0:0:0:1%eth0-with-a-zone-id-too-long-for-the-column");
        Map<String, Object> row = jdbc.queryForMap("select summary, ip from audit.audit_entry where entity_id = ?",
                entityId);
        assertThat((String) row.get("summary")).hasSize(500).startsWith("Reason: r");
        assertThat((String) row.get("ip")).hasSize(45);

        assertThatThrownBy(() -> audit.record(Actor.nobody(), "login failed", AuditCodes.ACCOUNT, entityId, "x", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> audit.record(Actor.nobody(), AuditCodes.LOGIN_FAILED, AuditCodes.ACCOUNT, entityId,
                " ", null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(AuditCodes.ACTIONS).hasSize(21).doesNotHaveDuplicates();
    }

    private int count() {
        return jdbc.queryForObject("select count(*) from audit.audit_entry where entity_id = ?", Integer.class,
                entityId);
    }
}
