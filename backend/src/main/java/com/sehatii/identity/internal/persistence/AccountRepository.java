package com.sehatii.identity.internal.persistence;

import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.AccountStatus;
import com.sehatii.identity.internal.domain.Role;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Accounts (identity.account). */
public interface AccountRepository extends JpaRepository<Account, Long> {

    /** AC-07's condition: does any account with this role exist (suspended ones included)? */
    boolean existsByRole(Role role);

    /** BR-02: emails are unique whatever their case ({@code account_email_uq} is on {@code lower(email)}). */
    boolean existsByEmailIgnoreCase(String email);

    /** BR-02: phones are unique across all accounts, in E.164 ({@code account_phone_uq}). */
    boolean existsByPhone(String phone);

    /** EP-003 by email: the account whose email equals this one whatever the case, on {@code account_email_uq}. */
    @Query("select a from Account a where lower(a.email) = lower(:email)")
    Optional<Account> findByEmailWithoutCase(@Param("email") String email);

    /** EP-003 by phone: the account with this E.164 phone ({@code account_phone_uq}). */
    Optional<Account> findByPhone(String phone);

    /** IF-01's {@code activeAdminIds} (the doctor seed): the ids with this role and status, lowest first. */
    @Query("select a.id from Account a where a.role = :role and a.status = :status order by a.id")
    List<Long> findIdsByRoleAndStatusOrderById(@Param("role") Role role, @Param("status") AccountStatus status);
}
