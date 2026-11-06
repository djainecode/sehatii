/**
 * Shared kernel (module map 1.2, section 1): identifiers, the injectable clock and the zone constant (IF-19),
 * error types, the {@code FileStore} interface (IF-18) and the outbound {@code SmsGateway} interface (IF-17).
 * No tables. Package name: S7-13 (decided).
 */
@ApplicationModule(displayName = "Shared kernel")
package com.sehatii.shared;

import org.springframework.modulith.ApplicationModule;
