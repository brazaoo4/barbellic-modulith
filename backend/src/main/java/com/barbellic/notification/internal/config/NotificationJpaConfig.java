package com.barbellic.notification.internal.config;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(basePackages = "com.barbellic.notification.internal.repository")
@EntityScan(basePackages = {
    "com.barbellic.notification.internal.domain",
    "org.springframework.modulith.events.jpa"
})
public class NotificationJpaConfig {
}
