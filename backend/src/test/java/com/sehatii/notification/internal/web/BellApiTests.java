package com.sehatii.notification.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.notification.internal.inbox.InboxStore;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The bell's four operations (contract 1.1; CMP-02; FR-NTF-11; slice 9 guide 0.3, section 2): T-4130 (EP-130, the
 * list), T-4131 (EP-131, the unread count), T-4132 (EP-132, one read), T-4139 (EP-139, all read), each with its error
 * and every role, and T-5006 (an account reads or marks another account's notification: 404, nothing changed).
 *
 * <p>The messages are written straight through {@link InboxStore}, as the handlers write them, with their own source
 * keys; the accounts' clean-up deletes them. The clock is fixed, so the read times are known.
 */
class BellApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final String LIST = "/api/v1/me/notifications";

    @Autowired
    InboxStore inbox;

    @BeforeEach
    void fixClock() {
        clock.fixAt(NOW);
    }

    /** A message in the account's inbox, created at {@code at}; its id. */
    private long message(long account, String event, String title, Long appointment, Instant at) {
        inbox.insert(account, event, title, "Body of " + title, appointment == null ? null : "APPOINTMENT",
                appointment, "test-" + UUID.randomUUID(), at);
        return jdbc.queryForObject("select max(id) from notification.inbox_message where account_id = ?", Long.class,
                account);
    }

    private ResultActions read(long account, String path) throws Exception {
        return mvc.perform(get(path).cookie(accounts.session(account)));
    }

    private ResultActions mark(long account, String path) throws Exception {
        return mvc.perform(post(path).cookie(accounts.sessionWithCsrf(account))
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE));
    }

    private Instant readAt(long id) {
        OffsetDateTime at = jdbc.queryForObject("select read_at from notification.inbox_message where id = ?",
                OffsetDateTime.class, id);
        return at == null ? null : at.toInstant();
    }

    @Test
    void t4130_theCallersMessages_newestFirst_aPageAtATime_asTheyWereWritten() throws Exception {
        long patient = accounts.create("PATIENT");
        long other = accounts.create("PATIENT");
        long oldest = message(patient, "BOOKING_CONFIRMED", "Booking confirmed", 5521L, NOW.minusSeconds(7200));
        long middle = message(patient, "CANCELLED_BY_DOCTOR", "Appointment cancelled", 5521L, NOW.minusSeconds(3600));
        long newest = message(patient, "APPLICATION_RECEIVED", "Application received", null, NOW.minusSeconds(60));
        message(other, "REMINDER", "Not yours", 77L, NOW);
        inbox.markRead(patient, oldest, NOW.minusSeconds(7000));

        read(patient, LIST + "?page=1&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) newest, (int) middle)))
                .andExpect(jsonPath("$.items[0].event").value("APPLICATION_RECEIVED"))
                .andExpect(jsonPath("$.items[0].target").isEmpty())
                .andExpect(jsonPath("$.items[1].title").value("Appointment cancelled"))
                .andExpect(jsonPath("$.items[1].body").value("Body of Appointment cancelled"))
                .andExpect(jsonPath("$.items[1].createdAt").value("2027-01-04T07:00:00Z"))
                .andExpect(jsonPath("$.items[1].readAt").isEmpty())
                .andExpect(jsonPath("$.items[1].target.kind").value("APPOINTMENT"))
                .andExpect(jsonPath("$.items[1].target.id").value(5521))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        read(patient, LIST + "?page=2&size=2")
                .andExpect(jsonPath("$.items[*].id", contains((int) oldest)))
                .andExpect(jsonPath("$.items[0].readAt").value("2027-01-04T06:03:20Z"));
        read(patient, LIST + "?page=3&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(3));
        // no parameters: page 1, 10 a page
        read(patient, LIST)
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void t4130_theParameters_400_noSession_401_andEveryRoleReadsItsOwn() throws Exception {
        long patient = accounts.create("PATIENT");
        read(patient, LIST + "?page=0&size=51")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='page')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='size')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='size')].params.max").value(50));
        read(patient, LIST + "?size=ten")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='size')].code").value("INVALID_FORMAT"));
        mvc.perform(get(LIST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            long account = accounts.create(role);
            long own = message(account, "BOOKING_CONFIRMED", "For the " + role, 1L, NOW);
            read(account, LIST)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[*].id", contains((int) own)))
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
    }

    @Test
    void t4131_theUnreadCount_theCallersOnly_everyRole_andNoSession401() throws Exception {
        long patient = accounts.create("PATIENT");
        long other = accounts.create("PATIENT");
        long first = message(patient, "BOOKING_CONFIRMED", "One", 1L, NOW.minusSeconds(30));
        message(patient, "REMINDER", "Two", 1L, NOW.minusSeconds(20));
        message(patient, "RESCHEDULED", "Three", 2L, NOW.minusSeconds(10));
        message(other, "REMINDER", "Not yours", 3L, NOW);
        inbox.markRead(patient, first, NOW);
        read(patient, LIST + "/unread-count")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(2));
        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            read(accounts.create(role), LIST + "/unread-count")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.unread").value(0));
        }
        mvc.perform(get(LIST + "/unread-count"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }

    @Test
    void t4132_oneRead_204_aRepeatKeepsTheFirstTime_anUnknownId404_andTheCsrfAndSessionChecks() throws Exception {
        long patient = accounts.create("PATIENT");
        long id = message(patient, "BOOKING_CONFIRMED", "Booking confirmed", 1L, NOW.minusSeconds(60));
        mark(patient, LIST + "/" + id + "/read").andExpect(status().isNoContent());
        assertThat(readAt(id)).isEqualTo(NOW);
        clock.advance(Duration.ofMinutes(5));
        mark(patient, LIST + "/" + id + "/read").andExpect(status().isNoContent());
        assertThat(readAt(id)).as("a repeat changes nothing").isEqualTo(NOW);
        read(patient, LIST + "/unread-count").andExpect(jsonPath("$.unread").value(0));

        mark(patient, LIST + "/999999999/read")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mark(patient, LIST + "/0/read")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mark(patient, LIST + "/abc/read")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='notificationId')].code").value("INVALID_FORMAT"));
        long unread = message(patient, "REMINDER", "Reminder", 1L, NOW);
        mvc.perform(post(LIST + "/" + unread + "/read").cookie(accounts.session(patient)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(post(LIST + "/" + unread + "/read").cookie(WebTestSupport.csrfCookie())
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        assertThat(readAt(unread)).isNull();
        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            long account = accounts.create(role);
            long own = message(account, "BOOKING_CONFIRMED", "For the " + role, 1L, NOW);
            mark(account, LIST + "/" + own + "/read").andExpect(status().isNoContent());
            assertThat(readAt(own)).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        }
    }

    @Test
    void t5006_anAccountReadsOrMarksAnotherAccountsNotification_404_andNothingChanges() throws Exception {
        long owner = accounts.create("PATIENT");
        long intruder = accounts.create("DOCTOR");
        long theirs = message(owner, "CANCELLED_BY_DOCTOR", "Appointment cancelled", 9L, NOW);
        mark(intruder, LIST + "/" + theirs + "/read")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(readAt(theirs)).isNull();
        read(intruder, LIST).andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.totalItems").value(0));
        mark(intruder, LIST + "/read-all").andExpect(status().isNoContent());
        assertThat(readAt(theirs)).as("read-all marks the caller's own only").isNull();
        read(owner, LIST + "/unread-count").andExpect(jsonPath("$.unread").value(1));
    }

    @Test
    void t4139_allRead_204_theCallersOnly_everyRole_andTheCsrfAndSessionChecks() throws Exception {
        long patient = accounts.create("PATIENT");
        long other = accounts.create("PATIENT");
        long a = message(patient, "BOOKING_CONFIRMED", "One", 1L, NOW.minusSeconds(30));
        long b = message(patient, "REMINDER", "Two", 1L, NOW.minusSeconds(20));
        long earlier = message(patient, "RESCHEDULED", "Three", 2L, NOW.minusSeconds(10));
        long notYours = message(other, "REMINDER", "Not yours", 3L, NOW);
        inbox.markRead(patient, earlier, NOW.minusSeconds(5));
        mark(patient, LIST + "/read-all").andExpect(status().isNoContent());
        assertThat(readAt(a)).isEqualTo(NOW);
        assertThat(readAt(b)).isEqualTo(NOW);
        assertThat(readAt(earlier)).as("a message read already keeps its time").isEqualTo(NOW.minusSeconds(5));
        assertThat(readAt(notYours)).isNull();
        read(patient, LIST + "/unread-count").andExpect(jsonPath("$.unread").value(0));
        mark(patient, LIST + "/read-all").andExpect(status().isNoContent());

        mvc.perform(post(LIST + "/read-all").cookie(accounts.session(other)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(post(LIST + "/read-all").cookie(WebTestSupport.csrfCookie())
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isUnauthorized());
        assertThat(readAt(notYours)).isNull();
        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            mark(accounts.create(role), LIST + "/read-all").andExpect(status().isNoContent());
        }
    }
}
