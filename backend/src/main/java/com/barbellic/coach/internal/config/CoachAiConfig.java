package com.barbellic.coach.internal.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CoachAiProperties.class)
public class CoachAiConfig {
}
