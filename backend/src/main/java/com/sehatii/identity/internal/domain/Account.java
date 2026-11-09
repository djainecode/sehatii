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

/**
 * An account (class diagrams 1.2; table identity.account, V003). D3 maps what sessions need (the role and the
 * status, read at each refresh); D4's first admin (AC-07) and slice 1 map the rest. The unmapped columns are
 * nullable or have a default, so {@code validate} and inserts are fine.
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

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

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
}
