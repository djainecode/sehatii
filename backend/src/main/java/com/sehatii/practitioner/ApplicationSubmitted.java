package com.sehatii.practitioner;

/**
 * EV-07 ApplicationSubmitted (module map 1.2, section 4; S5-08): an application was stored (AA-01, EP-050). Its
 * consumer is notification's NT-10, the in-app alert to every active admin, with the applicant's names read through
 * IF-07 {@link PracticeQuery#application}. The payload carries the id only (log 17.2). Published inside EP-050's
 * transaction, so it reaches the listener only if the application commits.
 *
 * @param applicationId {@code practitioner.application.id}
 */
public record ApplicationSubmitted(long applicationId) {
}
