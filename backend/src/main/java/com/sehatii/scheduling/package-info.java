/**
 * Scheduling (log 17.1): appointments, status history, appointment links, the doctor snapshot
 * (IF-09 to IF-11; implements IF-08). The booking engine and its lock (log 6.4, rule L-1) live here.
 *
 * <p>Allowed dependencies (module map 1.2, section 2.1; OP-05 check 4, T-9002): practitioner, identity, directory, audit; plus the shared kernel, a shared module for all.
 */
@ApplicationModule(displayName = "Scheduling", allowedDependencies = { "practitioner", "identity", "directory", "audit" })
package com.sehatii.scheduling;

import org.springframework.modulith.ApplicationModule;
