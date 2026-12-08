package com.sehatii.practitioner;

/**
 * EV-08 ApplicationRejected (module map 1.2, section 4; S5-08): an admin rejected an application (AA-03, EP-055). Its
 * consumer is notification's NT-13, the email to the applicant, which reads the applicant's names, email, language and
 * the reason through IF-07 {@link PracticeQuery#application} when it renders. The payload carries the id only (log
 * 17.2). Published inside EP-055's transaction, so it reaches the listener only if the rejection commits.
 *
 * @param applicationId {@code practitioner.application.id}
 */
public record ApplicationRejected(long applicationId) {
}
