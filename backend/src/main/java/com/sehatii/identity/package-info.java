/**
 * Identity (log 17.1): accounts, roles and permissions as data, patient profiles, refresh tokens, OTP
 * challenges and proofs, account links, channel preferences (IF-01 to IF-06).
 *
 * <p>Allowed dependencies (module map 1.2, section 2.1; OP-05 check 4, T-9002): audit (IF-16); plus the shared kernel, a shared module for all.
 */
@ApplicationModule(displayName = "Identity", allowedDependencies = { "audit" })
package com.sehatii.identity;

import org.springframework.modulith.ApplicationModule;
