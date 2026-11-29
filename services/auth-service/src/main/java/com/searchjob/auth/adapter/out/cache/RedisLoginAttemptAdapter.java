package com.searchjob.auth.adapter.out.cache;

import com.searchjob.auth.application.port.out.LoginAttemptPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Redis-backed brute-force protection tracking failed login attempts per normalized email.
 */
@Component
public class RedisLoginAttemptAdapter implements LoginAttemptPort {

    private static final Logger log = LoggerFactory.getLogger(RedisLoginAttemptAdapter.class);
    private static final String ATTEMPT_PREFIX = "auth:login:attempts:";
    private static final String LOCKED_PREFIX = "auth:login:locked:";
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration ATTEMPT_WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;

    public RedisLoginAttemptAdapter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public boolean isLocked(String email) {
        String normalized = normalize(email);
        if (normalized == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(LOCKED_PREFIX + normalized));
        } catch (Exception ex) {
            log.error("[BruteForce] Failed to check lock status for email={}: {}", normalized, ex.getMessage());
            return false;
        }
    }

    @Override
    public void recordFailedAttempt(String email) {
        String normalized = normalize(email);
        if (normalized == null) {
            return;
        }
        try {
            String attemptKey = ATTEMPT_PREFIX + normalized;
            Long attempts = redisTemplate.opsForValue().increment(attemptKey);
            if (attempts != null && attempts == 1L) {
                redisTemplate.expire(attemptKey, ATTEMPT_WINDOW);
            }
            if (attempts != null && attempts >= MAX_FAILED_ATTEMPTS) {
                redisTemplate.opsForValue().set(LOCKED_PREFIX + normalized, "locked", LOCK_DURATION);
                log.warn("[BruteForce] Account locked for {}m due to {} failed attempts: email={}",
                        LOCK_DURATION.toMinutes(), attempts, normalized);
            }
        } catch (Exception ex) {
            log.error("[BruteForce] Failed to record failed login attempt for email={}: {}", normalized, ex.getMessage());
        }
    }

    @Override
    public void clearFailedAttempts(String email) {
        String normalized = normalize(email);
        if (normalized == null) {
            return;
        }
        try {
            redisTemplate.delete(ATTEMPT_PREFIX + normalized);
            redisTemplate.delete(LOCKED_PREFIX + normalized);
        } catch (Exception ex) {
            log.error("[BruteForce] Failed to clear attempts for email={}: {}", normalized, ex.getMessage());
        }
    }

    private String normalize(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return email.trim().toLowerCase();
    }
}
