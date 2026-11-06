/**
 * Notification (log 17.1, 9): in-app messages, deliveries, templates, the simulated SMS adapter
 * (implements IF-17). No other module calls it except through IF-17 (module map 1.2, section 3).
 */
@ApplicationModule(displayName = "Notification")
package com.sehatii.notification;

import org.springframework.modulith.ApplicationModule;
