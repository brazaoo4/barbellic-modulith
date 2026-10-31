package com.barbellic.progression.config;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(basePackages = "com.barbellic.progression.internal")
@EntityScan(basePackages = "com.barbellic.progression.domain")
public class ProgressionJpaConfig {
}
