package com.sehatii.identity.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;

/**
 * An account (class diagrams 1.2; table identity.account, V003). Step 7's D3 mapped what sessions need (the role and
 * the status, read at each refresh) and D4 the first admin's factory (AC-07). Slice 1's D1 adds the phone, the names
 * and the birth date, and AC-01's factory for a registered patient. The columns still unmapped (the suspension
 * columns, {@code last_login_at}, the timestamps) are nullable or have a default, so {@code validate} and inserts are
 * fine.
 */
@Entity
@Table(schema = "identity", name = "account")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private Role role;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "phone", length = 16)
    private String phone;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(name = "first_name", length = 60)
    private String firstName;

    @Column(name = "family_name", length = 60)
    private String familyName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(name = "language", nullable = false, length = 2)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private AccountStatus status = AccountStatus.ACTIVE;

    @Column(name = "setup_completed_at")
    private Instant setupCompletedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected Account() {
    }

    /**
     * AC-07 (state diagrams 1.3): the first admin, created at startup from configuration, already set up. Its
     * password hash comes from the configured password, and {@code setup_completed_at} and {@code email_verified_at}
     * are set at creation, because there is no setup link (CN7-12; log 4.7: an admin's email counts as verified once
     * set up). Admins carry no names or phone ({@code account_names_ck}, {@code account_phone_role_ck}).
     */
    public static Account firstAdmin(String email, String passwordHash, String language, Instant now) {
        Account account = new Account();
        account.role = Role.ADMIN;
        account.email = email;
        account.passwordHash = passwordHash;
        account.language = language;
        account.status = AccountStatus.ACTIVE;
        account.setupCompletedAt = now;
        account.emailVerifiedAt = now;
        return account;
    }

    /**
     * The doctor seed (S9-21 A, S9-22 B; seed guide 0.3, section 6.1): a DOCTOR account that's active, verified and
     * set up, with the configured password, so it logs in at once. No link (unlike EP-054's approval, slice 3).
     */
    public static Account seededDoctor(String email, String phone, String firstName, String familyName,
            String language, String passwordHash, Instant now) {
        Account account = new Account();
        account.role = Role.DOCTOR;
        account.email = email;
        account.phone = phone;
        account.firstName = firstName;
        account.familyName = familyName;
        account.passwordHash = passwordHash;
        account.language = language;
        account.status = AccountStatus.ACTIVE;
        account.setupCompletedAt = now;
        account.emailVerifiedAt = now;
        return account;
    }

    /**
     * AC-02 (state diagrams 1.3; slice 3, D3): the account of an approved doctor. Active, with no password, its setup
     * pending and its email not yet verified: the setup link does both (AC-04).
     */
    public static Account approvedDoctor(String email, String phone, String firstName, String familyName,
            String language) {
        Account account = new Account();
        account.role = Role.DOCTOR;
        account.email = email;
        account.phone = phone;
        account.firstName = firstName;
        account.familyName = familyName;
        account.language = language;
        account.status = AccountStatus.ACTIVE;
        return account;
    }

    /**
     * The seed generator's fake patient (FR-SEED-02; slice 8's D4): active, the email verified, the password hashed
     * from the configured one, so it logs in at once. No setup step, as for every patient, and no link.
     */
    public static Account seededPatient(String email, String phone, String firstName, String familyName,
            String language, String passwordHash, Instant now) {
        Account account = new Account();
        account.role = Role.PATIENT;
        account.email = email;
        account.phone = phone;
        account.firstName = firstName;
        account.familyName = familyName;
        account.passwordHash = passwordHash;
        account.language = language;
        account.status = AccountStatus.ACTIVE;
        account.emailVerifiedAt = now;
        return account;
    }

    /**
     * AC-01 (state diagrams 1.3): a registered patient, created when the registration's challenge is verified
     * (OT-02, EP-007). Active, with the password hash, names, phone, language and optional birth date the
     * registration waited with. The email is not verified yet (log 4.7: the account can log in and book before), and
     * there is no setup step for a patient, so {@code setup_completed_at} stays null.
     */
    public static Account patient(PatientRegistration registration) {
        Account account = new Account();
        account.role = Role.PATIENT;
        account.email = registration.email();
        account.phone = registration.phone();
        account.passwordHash = registration.passwordHash();
        account.firstName = registration.firstName();
        account.familyName = registration.familyName();
        account.birthDate = registration.birthDateValue();
        account.language = registration.language();
        account.status = AccountStatus.ACTIVE;
        return account;
    }

    public Long getId() {
        return id;
    }

    public Role getRole() {
        return role;
    }

    public String getEmail() {
        return email;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public String getPhone() {
        return phone;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getFamilyName() {
        return familyName;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getLanguage() {
        return language;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Instant getSetupCompletedAt() {
        return setupCompletedAt;
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }

    /** A doctor or admin whose setup link hasn't been used yet (state diagrams 1.3, the note on ACTIVE). */
    public boolean isSetupPending() {
        return role != Role.PATIENT && setupCompletedAt == null;
    }

    /** EP-011, or AC-04's setup link: the email is verified now, unless it already was. */
    public void verifyEmail(Instant now) {
        if (emailVerifiedAt == null) {
            emailVerifiedAt = now;
        }
    }

    /** EP-010: the new password's bcrypt hash (BR-05), from a reset or setup link. */
    public void setPasswordHash(String hash) {
        if (hash == null || hash.isBlank()) {
            throw new IllegalArgumentException("a password hash is required");
        }
        this.passwordHash = hash;
    }

    /** AC-04: the setup link is used, so the setup is done and the email is verified (FR-DOC-06). */
    public void completeSetup(Instant now) {
        if (setupCompletedAt == null) {
            setupCompletedAt = now;
        }
        verifyEmail(now);
    }
}
