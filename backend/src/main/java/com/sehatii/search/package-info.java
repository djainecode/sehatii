/**
 * Search (log 17.1, 8.5): the read model of searchable doctors. Reads next-available through IF-09.
 *
 * <p>Allowed dependencies (module map 1.2, section 2.1; OP-05 check 4, T-9002): scheduling, practitioner, identity (events only), directory; plus the shared kernel, a shared module for all.
 */
@ApplicationModule(displayName = "Search", allowedDependencies = { "scheduling", "practitioner", "identity", "directory" })
package com.sehatii.search;

import org.springframework.modulith.ApplicationModule;
