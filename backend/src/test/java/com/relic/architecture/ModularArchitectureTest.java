package com.relic.architecture;

import com.relic.RelicBackendApplication;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularArchitectureTest {

    @Test
    void businessModulesRespectModulithBoundaries() {
        // ApplicationModules.of(...) không bootstrap Spring Environment/application.yml.
        // Set property ngay trong test để verification dùng cùng strategy với runtime.
        var previous = System.getProperty("spring.modulith.detection-strategy");
        System.setProperty("spring.modulith.detection-strategy", "explicitly-annotated");

        try {
            ApplicationModules.of(RelicBackendApplication.class).verify();
        } finally {
            if (previous == null) {
                System.clearProperty("spring.modulith.detection-strategy");
            } else {
                System.setProperty("spring.modulith.detection-strategy", previous);
            }
        }
    }
}
