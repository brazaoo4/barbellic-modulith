package com.barbellic;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

public class ModularityTests {
    private final ApplicationModules modules = ApplicationModules.of(BarbellicApplication.class);

    @Test
    void verifiesModularArchitecture() {
        modules.verify();
    }

    @Test
    void generateDocumentation() {
        new Documenter(modules)
            .writeDocumentation()
            .writeAggregatingDocument();
    }
}
