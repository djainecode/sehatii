/**
 * Audit (log 11.3, 17.1): the append-only audit log, written through IF-16. Depends on no module.
 *
 * <p>Allowed dependencies (module map 1.2, section 2.1; OP-05 check 4, T-9002): none: the caller passes the actor (IF-16, finding 2); plus the shared kernel, a shared module for all.
 */
@ApplicationModule(displayName = "Audit", allowedDependencies = {})
package com.sehatii.audit;

import org.springframework.modulith.ApplicationModule;
