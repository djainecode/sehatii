package com.sehatii.identity.internal.application;

import com.sehatii.identity.AccountRegistered;
import com.sehatii.identity.EmailVerificationRequested;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.domain.OtpPurpose;
import com.sehatii.identity.internal.domain.PasswordRules;
import com.sehatii.identity.internal.domain.PatientRegistration;
import com.sehatii.identity.internal.domain.Phones;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import com.sehatii.identity.internal.persistence.OtpChallengeStore;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Patient registration with the phone OTP: EP-006 and EP-007 (log 4.1, 4.7, 4.8; FR-ACC-01, FR-ACC-02, FR-ACC-10 to
 * FR-ACC-12; BR-01 to BR-05; S4-6; CV-11; AC-01, OT-01 to OT-05; SQ-02's first half for the registration purpose).
 *
 * <p><b>Start</b> checks in permissions 1.8's order (section 1): the controller has already refused an account session
 * (403 FORBIDDEN, check 4); here come the OTP limits on the phone (check 5, when the phone is one BR-03 accepts, since
 * the limits are per number), then every field (check 6, all causes at once, CV-09.1), then the uniqueness of the
 * email and the phone across accounts as field codes (BR-02). Nothing is created: the checked details and the bcrypt
 * hash wait with the challenge (S4-6), and NT-16 goes out.
 *
 * <p><b>Verify</b> runs OT-02 to OT-04. On OT-02 it checks the email and phone again, which answer a top-level 409
 * EMAIL_TAKEN or PHONE_TAKEN, including a race lost to {@code account_email_uq} or {@code account_phone_uq}
 * (ConstraintCodes maps both). Then AC-01: the account, its OWN profile, its channel choices (S5-28 A), its
 * EMAIL_VERIFICATION link (24 hours, no token until notification mints it, S5-02 B), and the events EV-01
 * AccountRegistered and EV-04 EmailVerificationRequested with the link's id (S9-12). EV-01 has no listener in v1 (its
 * only consumer is ST6), so nothing is stored for it; EV-04's publication is stored with the commit and notification's
 * NT-14 listener sends the email after it.
 */
@Service
public class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

    /** Contract 1.1, {@code PersonName} and {@code Email}. */
    static final int MAX_NAME = 60;
    static final int MAX_EMAIL = 254;
    static final List<String> LANGUAGES = List.of("ar", "fr", "en");
    static final LocalDate OLDEST_BIRTH_DATE = LocalDate.of(1900, 1, 1);
    /** A practical email shape: something, one '@', something with a dot, no spaces. */
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern HANDLE = Pattern.compile("^[A-Za-z0-9_-]{20,200}$");
    private static final Pattern CODE = Pattern.compile("^[0-9]{6}$");

    /** EP-006's body after reading (contract 1.1, {@code RegistrationStartRequest}), untrimmed. */
    public record Form(String firstName, String familyName, String phone, String email, String password,
            String language, String birthDate) {
    }

    private final OtpChallengeService otp;
    private final AccountRepository accounts;
    private final AccountRowsStore rows;
    private final PasswordEncoder passwords;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    RegistrationService(OtpChallengeService otp, AccountRepository accounts, AccountRowsStore rows,
            PasswordEncoder passwords, JsonMapper json, ApplicationEventPublisher events, Clock clock) {
        this.otp = otp;
        this.accounts = accounts;
        this.rows = rows;
        this.passwords = passwords;
        this.json = json;
        this.events = events;
        this.clock = clock;
    }

    /** EP-006: checks, then OT-01 and NT-16. */
    @Transactional
    public OtpChallengeService.Started start(Form form) {
        Instant now = clock.now().truncatedTo(ChronoUnit.SECONDS);
        Optional<String> phone = Phones.normalize(form.phone());
        if (phone.isPresent()) {
            otp.lockAndCheckLimits(phone.get(), OtpPurpose.REGISTRATION, now);
        }
        String firstName = trim(form.firstName());
        String familyName = trim(form.familyName());
        String email = trim(form.email());
        List<Problem.FieldProblem> problems = new ArrayList<>();
        checkName("firstName", firstName, problems);
        checkName("familyName", familyName, problems);
        boolean phoneOk = false;
        if (blank(form.phone())) {
            problems.add(InvalidFieldsException.field("phone", ErrorCode.REQUIRED));
        } else if (phone.isEmpty()) {
            problems.add(InvalidFieldsException.field("phone", ErrorCode.PHONE_NOT_ACCEPTED));
        } else {
            phoneOk = true;
        }
        boolean emailOk = false;
        if (email == null) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.REQUIRED));
        } else if (email.length() > MAX_EMAIL) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.TOO_LONG,
                    Map.of("max", MAX_EMAIL, "unit", "CHARACTERS")));
        } else if (!EMAIL.matcher(email).matches()) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.INVALID_FORMAT));
        } else {
            emailOk = true;
        }
        PasswordRules.check(form.password()).ifPresent(v ->
                problems.add(InvalidFieldsException.field("password", ErrorCode.valueOf(v.code()), v.params())));
        if (form.language() == null) {
            problems.add(InvalidFieldsException.field("language", ErrorCode.REQUIRED));
        } else if (!LANGUAGES.contains(form.language())) {
            problems.add(InvalidFieldsException.field("language", ErrorCode.NOT_ALLOWED, Map.of("allowed", LANGUAGES)));
        }
        String birthDate = checkBirthDate(form.birthDate(), problems);
        if (emailOk && accounts.existsByEmailIgnoreCase(email)) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.EMAIL_TAKEN));
        }
        if (phoneOk && accounts.existsByPhone(phone.get())) {
            problems.add(InvalidFieldsException.field("phone", ErrorCode.PHONE_TAKEN));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        PatientRegistration registration = new PatientRegistration(firstName, familyName, phone.get(), email,
                form.language(), birthDate, passwords.encode(form.password()));
        return otp.open(OtpPurpose.REGISTRATION, phone.get(), null, json.writeValueAsString(registration),
                form.language(), now);
    }

    /** EP-007: OT-02 to OT-04, then AC-01 on OT-02; the new account's id. */
    @Transactional(noRollbackFor = OtpRefusedException.class)
    public long verify(String challengeId, String code) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        if (blank(challengeId)) {
            problems.add(InvalidFieldsException.field("challengeId", ErrorCode.REQUIRED));
        } else if (!HANDLE.matcher(challengeId).matches()) {
            problems.add(InvalidFieldsException.field("challengeId", ErrorCode.INVALID_FORMAT));
        }
        if (blank(code)) {
            problems.add(InvalidFieldsException.field("code", ErrorCode.REQUIRED));
        } else if (!CODE.matcher(code).matches()) {
            problems.add(InvalidFieldsException.field("code", ErrorCode.INVALID_FORMAT));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        Instant now = clock.now().truncatedTo(ChronoUnit.SECONDS);
        OtpChallengeStore.Row verified = otp.verify(OtpPurpose.REGISTRATION, challengeId, code, now);
        PatientRegistration registration = json.readValue(verified.registrationPayload(), PatientRegistration.class);
        // BR-02 again (S4-6): taken meanwhile is a top-level 409, and a race lost to the unique indexes is mapped
        // to the same codes by ConstraintCodes. Either way the transaction rolls back and the challenge stays OPEN.
        if (accounts.existsByEmailIgnoreCase(registration.email())) {
            throw CodedException.of(ErrorCode.EMAIL_TAKEN, "email taken since the registration started");
        }
        if (accounts.existsByPhone(registration.phone())) {
            throw CodedException.of(ErrorCode.PHONE_TAKEN, "phone taken since the registration started");
        }
        long accountId = accounts.saveAndFlush(Account.patient(registration)).getId();
        rows.insertOwnProfile(accountId, registration.firstName(), registration.familyName());
        rows.insertChannelDefaults(accountId);
        long linkId = rows.issueLink(accountId, LinkKind.EMAIL_VERIFICATION.name(), now,
                LinkKind.EMAIL_VERIFICATION.expiryFrom(now));
        events.publishEvent(new AccountRegistered(accountId, "PATIENT"));
        events.publishEvent(new EmailVerificationRequested(accountId, linkId));
        log.info("Registration (AC-01): patient account {} created", accountId);
        return accountId;
    }

    private static void checkName(String field, String value, List<Problem.FieldProblem> problems) {
        if (value == null) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.REQUIRED));
        } else if (value.length() > MAX_NAME) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.TOO_LONG,
                    Map.of("max", MAX_NAME, "unit", "CHARACTERS")));
        }
    }

    /** The birth date as ISO text, or null; a problem when it isn't a date, isn't in the past or is before 1900. */
    private String checkBirthDate(String typed, List<Problem.FieldProblem> problems) {
        if (typed == null) {
            return null;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(typed);
        } catch (DateTimeParseException e) {
            problems.add(InvalidFieldsException.field("birthDate", ErrorCode.INVALID_FORMAT));
            return null;
        }
        LocalDate latest = clock.today().minusDays(1);
        if (date.isBefore(OLDEST_BIRTH_DATE) || date.isAfter(latest)) {
            problems.add(InvalidFieldsException.field("birthDate", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", OLDEST_BIRTH_DATE.toString(), "max", latest.toString())));
            return null;
        }
        return date.toString();
    }

    /** Trimmed, or null when nothing is left (PersonName: "Trimmed by the server"). */
    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
