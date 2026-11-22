package com.barbellic.progression.internal.config;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(basePackages = "com.barbellic.progression.internal.repository")
@EntityScan(basePackages = {
    "com.barbellic.progression.internal.domain",
    "org.springframework.modulith.events.jpa"
})
public class ProgressionJpaConfig {
}
