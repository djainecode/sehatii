package com.sehatii.identity.internal.persistence;

import com.sehatii.identity.internal.domain.Account;
import org.springframework.data.jpa.repository.JpaRepository;

/** Accounts (identity.account). */
public interface AccountRepository extends JpaRepository<Account, Long> {
}
