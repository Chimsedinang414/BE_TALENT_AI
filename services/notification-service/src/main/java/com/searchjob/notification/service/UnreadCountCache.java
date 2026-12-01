package com.searchjob.notification.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class UnreadCountCache {
    private static final String KEY_PREFIX = "notification:unread:";
    private static final String USERS_KEY = "notification:unread:users";
    private final StringRedisTemplate redis;

    public UnreadCountCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public Long get(String userId) {
        try {
            String value = redis.opsForValue().get(KEY_PREFIX + userId);
            return value == null ? null : Long.parseLong(value);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public void put(String userId, long count) {
        try {
            redis.opsForValue().set(KEY_PREFIX + userId, Long.toString(Math.max(0, count)), Duration.ofMinutes(10));
            if (count > 0) redis.opsForSet().add(USERS_KEY, userId);
            else redis.opsForSet().remove(USERS_KEY, userId);
        } catch (RuntimeException ignored) {
            // MongoDB remains authoritative when Redis is unavailable.
        }
    }

    public void invalidate(String userId) {
        try {
            redis.delete(KEY_PREFIX + userId);
        } catch (RuntimeException ignored) {
            // A short cache TTL bounds stale values if Redis cannot be reached.
        }
    }

    public java.util.Set<String> cachedUsers() {
        try {
            java.util.Set<String> users = redis.opsForSet().members(USERS_KEY);
            return users == null ? java.util.Set.of() : users;
        } catch (RuntimeException ex) {
            return java.util.Set.of();
        }
    }
}
