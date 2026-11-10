package com.sehatii;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;

/**
 * Sehatii, the modular monolith (log 17.1 to 17.3). Each direct sub-package is one Spring Modulith application
 * module; its root package is its public API, and {@code internal} holds web, application, domain and
 * persistence (log 17.3, TC-03).
 *
 * <p>The shared kernel is Spring Modulith's shared module: every module may depend on it, and the allowed
 * dependencies each module declares in its {@code package-info.java} are module map 1.2's arrows (section 2.1),
 * which Spring Modulith's verification checks on every build (OP-05 check 4, T-9002, NFR-MNT-01).
 */
@SpringBootApplication
@Modulithic(sharedModules = "shared")
public class SehatiiApplication {

    public static void main(String[] args) {
        SpringApplication.run(SehatiiApplication.class, args);
    }
}
