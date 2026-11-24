package com.searchjob.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * Service responsible for writing JWT revocation entries to Redis.
 *
 * Key patterns:
 *   - blacklist:token:{jti}   — revoke a specific access token (on logout)
 *   - blacklist:user:{userId} — revoke ALL tokens for a user (on account lock/disable)
 *
 * TTL is set to the remaining lifetime of the access token so entries
 * auto-expire and don't accumulate indefinitely.
 *
 * The API Gateway reads these keys to reject blacklisted tokens
 * before proxying to downstream services.
 */
@Service
public class TokenBlacklistService {

    private static final Logger log = LoggerFactory.getLogger(TokenBlacklistService.class);

    private static final String TOKEN_PREFIX = "blacklist:token:";
    private static final String USER_PREFIX = "blacklist:user:";

    private final StringRedisTemplate redisTemplate;

    public TokenBlacklistService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * Blacklist a specific access token by its JTI claim.
     * Used when a user logs out — their current access token is revoked.
     *
     * @param jti           JWT ID of the access token
     * @param ttlSeconds    remaining lifetime of the token (so the key auto-expires)
     */
    public void blacklistToken(String jti, long ttlSeconds) {
        if (jti == null || jti.isBlank()) {
            log.warn("[TokenBlacklist] Attempted to blacklist a token with null/blank JTI — skipping");
            return;
        }

        long effectiveTtl = Math.max(ttlSeconds, 1);
        try {
            redisTemplate.opsForValue().set(
                TOKEN_PREFIX + jti,
                "revoked",
                Duration.ofSeconds(effectiveTtl)
            );
            log.info("[TokenBlacklist] Token blacklisted: jti={}, ttl={}s", jti, effectiveTtl);
        } catch (Exception e) {
            // Log but do not throw — blacklist failure should not break logout flow
            log.error("[TokenBlacklist] Failed to blacklist token jti={}: {}", jti, e.getMessage());
        }
    }

    /**
     * Blacklist ALL tokens for a user by their user ID.
     * Used when an admin locks/disables a user account — all their
     * outstanding access tokens are invalidated immediately.
     *
     * @param userId        the user whose tokens should be revoked
     * @param ttlSeconds    access token TTL (tokens issued before this will have expired by then)
     */
    public void blacklistUser(UUID userId, long ttlSeconds) {
        if (userId == null) {
            log.warn("[TokenBlacklist] Attempted to blacklist a null userId — skipping");
            return;
        }

        long effectiveTtl = Math.max(ttlSeconds, 1);
        try {
            redisTemplate.opsForValue().set(
                USER_PREFIX + userId,
                "locked",
                Duration.ofSeconds(effectiveTtl)
            );
            log.info("[TokenBlacklist] User blacklisted: userId={}, ttl={}s", userId, effectiveTtl);
        } catch (Exception e) {
            log.error("[TokenBlacklist] Failed to blacklist userId={}: {}", userId, e.getMessage());
        }
    }
}
