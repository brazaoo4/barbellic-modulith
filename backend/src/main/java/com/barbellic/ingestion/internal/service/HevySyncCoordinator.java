package com.barbellic.ingestion.internal.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

@Service
public class HevySyncCoordinator {

    private static final Duration LOCK_TTL = Duration.ofMinutes(5);
    private final StringRedisTemplate redisTemplate;
    private final HevySyncService syncService;

    public HevySyncCoordinator(StringRedisTemplate redisTemplate, HevySyncService syncService) {
        this.redisTemplate = redisTemplate;
        this.syncService = syncService;
    }

    public HevySyncService.SyncResult syncUserWorkouts(UUID userId) {
        String lockKey = "lock:sync:" + userId;
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(lockKey, "1",  LOCK_TTL);
        if (!Boolean.TRUE.equals(acquired)) {
            return new HevySyncService.SyncResult("ALREADY_RUNNING", 0, null);
        }
        try {
            return syncService.syncUserWorkouts(userId);
        } finally {
            redisTemplate.delete(lockKey);
        }
    }
}
