package com.searchjob.auth.adapter.out.cache;

import com.searchjob.auth.application.port.out.TokenRevocationPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Outbound Redis adapter writing JWT revocation entries read by the API Gateway.
 */
@Component
public class RedisTokenRevocationAdapter implements TokenRevocationPort {

    private static final Logger log = LoggerFactory.getLogger(RedisTokenRevocationAdapter.class);

    private static final String TOKEN_PREFIX = "blacklist:token:";
    private static final String USER_PREFIX = "blacklist:user:";
    private static final String REVOKED_USER_PREFIX = "revoked:user:";

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;

    public RedisTokenRevocationAdapter(ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.redisTemplateProvider = redisTemplateProvider;
    }

    @Override
    public void blacklistToken(String jti, long ttlSeconds) {
        if (jti == null || jti.isBlank()) {
            log.warn("[TokenBlacklist] Attempted to blacklist a token with null/blank JTI — skipping");
            return;
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            log.warn("[TokenBlacklist] StringRedisTemplate is not available; skipping blacklist for jti={}", jti);
            return;
        }

        long effectiveTtl = Math.max(ttlSeconds, 1);
        try {
            redisTemplate.opsForValue().set(TOKEN_PREFIX + jti, "revoked", Duration.ofSeconds(effectiveTtl));
            log.info("[TokenBlacklist] Token blacklisted: jti={}, ttl={}s", jti, effectiveTtl);
        } catch (Exception e) {
            // Log but do not throw — blacklist failure should not break logout flow.
            log.error("[TokenBlacklist] Failed to blacklist token jti={}: {}", jti, e.getMessage());
        }
    }

    @Override
    public void blacklistUser(UUID userId, long ttlSeconds) {
        if (userId == null) {
            log.warn("[TokenBlacklist] Attempted to blacklist a null userId — skipping");
            return;
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            log.warn("[TokenBlacklist] StringRedisTemplate is not available; skipping blacklist for userId={}", userId);
            return;
        }

        long effectiveTtl = Math.max(ttlSeconds, 1);
        try {
            redisTemplate.opsForValue().set(USER_PREFIX + userId, "locked", Duration.ofSeconds(effectiveTtl));
            log.info("[TokenBlacklist] User blacklisted: userId={}, ttl={}s", userId, effectiveTtl);
        } catch (Exception e) {
            log.error("[TokenBlacklist] Failed to blacklist userId={}: {}", userId, e.getMessage());
        }
    }

    @Override
    public void revokeUserTokensAfter(UUID userId, Instant validAfter, long ttlSeconds) {
        if (userId == null || validAfter == null) {
            return;
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            log.warn("[TokenRevocation] StringRedisTemplate is not available; skipping revocation for userId={}", userId);
            return;
        }

        long effectiveTtl = Math.max(ttlSeconds, 1);
        String epochSec = String.valueOf(validAfter.getEpochSecond());
        try {
            redisTemplate.opsForValue().set(REVOKED_USER_PREFIX + userId, epochSec, Duration.ofSeconds(effectiveTtl));
            log.info("[TokenRevocation] User tokens revoked up to epoch={} for userId={}, ttl={}s", epochSec, userId, effectiveTtl);
        } catch (Exception e) {
            log.error("[TokenRevocation] Failed to write revoked:user:{} to Redis: {}", userId, e.getMessage());
        }
    }
}
