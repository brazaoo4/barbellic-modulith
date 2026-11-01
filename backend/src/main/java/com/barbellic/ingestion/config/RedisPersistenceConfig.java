package com.barbellic.ingestion.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.repository.configuration.EnableRedisRepositories;

@Configuration
@EnableRedisRepositories(basePackages = "com.barbellic.ingestion.internal.redis")
public class RedisPersistenceConfig {
}
