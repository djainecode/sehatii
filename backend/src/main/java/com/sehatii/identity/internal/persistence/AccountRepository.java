package com.sehatii.identity.internal.persistence;

import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;

/** Accounts (identity.account). */
public interface AccountRepository extends JpaRepository<Account, Long> {

    /** AC-07's condition: does any account with this role exist (suspended ones included)? */
    boolean existsByRole(Role role);

    /** BR-02: emails are unique whatever their case ({@code account_email_uq} is on {@code lower(email)}). */
    boolean existsByEmailIgnoreCase(String email);
}
