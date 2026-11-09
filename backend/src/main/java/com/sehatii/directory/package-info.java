/**
 * Directory (log 17.1): reference data with translations and synonyms, and the platform settings (IF-12, IF-13).
 * Depends on no other module (TC-20).
 *
 * <p>Allowed dependencies (module map 1.2, section 2.1; OP-05 check 4, T-9002): none (TC-20; it owns PolicyValueUsage, which practitioner implements); plus the shared kernel, a shared module for all.
 */
@ApplicationModule(displayName = "Directory", allowedDependencies = {})
package com.sehatii.directory;

import org.springframework.modulith.ApplicationModule;
