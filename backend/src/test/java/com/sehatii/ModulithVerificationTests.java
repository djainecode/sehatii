package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

/**
 * T-9002, OP-05 check 4 (NFR-MNT-01; TC-20; log 17.4; module map 1.2, section 2.1): Spring Modulith's verification
 * of the module map, in CI. It fails the build on a cycle, on a module reaching into another's {@code internal}
 * packages, and on a dependency the module's {@code allowedDependencies} doesn't list. Those lists are module map
 * 1.2's arrows, with the shared kernel as Spring Modulith's shared module. No Spring context, no database: it reads
 * the compiled classes.
 */
class ModulithVerificationTests {

    @Test
    void t9002_springModulithVerifiesTheModuleMap() {
        ApplicationModules modules = ApplicationModules.of(SehatiiApplication.class);
        Set<String> names = modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString)
                .collect(Collectors.toSet());
        System.out.println("T-9002 modules: " + names);
        assertThat(names).contains("shared", "identity", "scheduling");
        modules.verify();
    }
}
