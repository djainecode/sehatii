package com.sehatii.practitioner.internal.practice;

import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * The doctor behind a practice call (slice 4, D1): the caller's doctor profile, through IF-07's
 * {@code doctorIdOfAccount} (S5-11 c). {@code /practice/**} is DOCTOR only (the security filter), and every practice
 * service checks PRACTICE_MANAGE; an account with the role and no profile is refused with 403 FORBIDDEN, as slice 8's
 * marks are. Another doctor's offering or type answers 404 in the services that read one (OWN-03).
 */
@Component
public class PracticeAccess {

    private final PracticeQuery practice;

    PracticeAccess(PracticeQuery practice) {
        this.practice = practice;
    }

    /** The caller's doctor profile id, or 403 FORBIDDEN. */
    public long doctorOf(long accountId) {
        return practice.doctorIdOfAccount(accountId)
                .orElseThrow(() -> CodedException.of(ErrorCode.FORBIDDEN, "no doctor profile for this account"));
    }
}
