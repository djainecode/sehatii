package com.sehatii.identity;

import com.sehatii.identity.internal.domain.Phones;
import java.util.Optional;

/**
 * BR-03 for the other modules: the phones an account may have are Algerian mobiles in E.164, and identity alone
 * decides which (log 4.8; {@code Phones}, T-1515). Practitioner's application form (EP-050, slice 3) takes the phone
 * the doctor's account will have, so it asks here, and an application's phone is always one an account could hold
 * (V004's {@code application_phone_ck} has the same shape). Not among class diagrams 1.2's interfaces: a CN-9 line
 * (slice 3 guide 0.2, section 7).
 */
public final class AccountPhones {

    private AccountPhones() {
    }

    /** The phone in E.164 if BR-03 accepts it, else empty; anything else is PHONE_NOT_ACCEPTED on a form. */
    public static Optional<String> normalize(String typed) {
        return Phones.normalize(typed);
    }
}
