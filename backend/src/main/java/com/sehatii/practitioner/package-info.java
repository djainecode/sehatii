/**
 * Practitioner (log 17.1): applications, doctor profiles, offerings, windows, days off, consultation
 * types, policies, file records (IF-07, IF-22; implements IF-14 and IF-15).
 *
 * <p>Allowed dependencies (module map 1.2, section 2.1; OP-05 check 4, T-9002): identity, directory, audit; plus the shared kernel, a shared module for all.
 */
@ApplicationModule(displayName = "Practitioner", allowedDependencies = { "identity", "directory", "audit" })
package com.sehatii.practitioner;

import org.springframework.modulith.ApplicationModule;
