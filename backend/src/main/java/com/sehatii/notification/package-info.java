/**
 * Notification (log 17.1, 9): in-app messages, deliveries, templates, the simulated SMS adapter
 * (implements IF-17). No other module calls it except through IF-17 (module map 1.2, section 3).
 *
 * <p>Allowed dependencies (module map 1.2, section 2.1; OP-05 check 4, T-9002): scheduling, practitioner, identity, directory; plus the shared kernel, a shared module for all.
 */
@ApplicationModule(displayName = "Notification", allowedDependencies = { "scheduling", "practitioner", "identity", "directory" })
package com.sehatii.notification;

import org.springframework.modulith.ApplicationModule;
