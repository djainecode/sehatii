package com.sehatii;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Sehatii, the modular monolith (log 17.1 to 17.3). Each direct sub-package is one Spring Modulith application
 * module; its root package is its public API, and {@code internal} holds web, application, domain and
 * persistence (log 17.3, TC-03).
 */
@SpringBootApplication
public class SehatiiApplication {

    public static void main(String[] args) {
        SpringApplication.run(SehatiiApplication.class, args);
    }
}
