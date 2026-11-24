package com.barbellic.notification.internal.service;

import com.barbellic.notification.internal.config.NotificationProperties;
import com.barbellic.notification.internal.domain.ChannelType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

@Component
public class ChannelRateLimiter {
    private static final Duration WINDOW = Duration.ofSeconds(60);

    private final StringRedisTemplate redisTemplate;
    private final NotificationProperties properties;

    public ChannelRateLimiter(StringRedisTemplate redisTemplate, NotificationProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    public boolean tryAcquire(UUID userId, ChannelType channel) {
        String key = "notif:rl:" + channel.name().toLowerCase(Locale.ROOT) + ":" + userId;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count == null) {
            return false;
        }
        if (count == 1 || redisTemplate.getExpire(key) < 0) {
            redisTemplate.expire(key, WINDOW);
        }
        return count <= properties.maxWindowMessages();
    }
}
