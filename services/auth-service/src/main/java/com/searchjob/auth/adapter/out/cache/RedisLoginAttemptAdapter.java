package com.searchjob.auth.adapter.out.cache;

import com.searchjob.auth.application.port.out.LoginAttemptPort;
import com.searchjob.auth.domain.exception.AuthSecurityStateUnavailableException;
import com.searchjob.auth.domain.service.EmailNormalizer;
import com.searchjob.auth.domain.service.TokenHashUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Redis-backed brute-force protection combining (email, clientIp), clientIp, and
 * high-threshold account limits using atomic Lua counters and fail-closed lock checks.
 */
@Component
public class RedisLoginAttemptAdapter implements LoginAttemptPort {

    private static final Logger log = LoggerFactory.getLogger(RedisLoginAttemptAdapter.class);
    private static final String ATTEMPT_PREFIX = "auth:login:attempts:";
    private static final String LOCKED_PREFIX = "auth:login:locked:";
    private static final int MAX_PAIR_ATTEMPTS = 5;
    private static final int MAX_IP_ATTEMPTS = 20;
    private static final int MAX_DISTRIBUTED_EMAIL_ATTEMPTS = 15;
    private static final Duration ATTEMPT_WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private static final DefaultRedisScript<Long> RECORD_ATTEMPT_SCRIPT = createRecordAttemptScript();

    private final StringRedisTemplate redisTemplate;

    public RedisLoginAttemptAdapter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public boolean isLocked(String email, String clientIp) {
        String normalizedEmail = EmailNormalizer.canonicalize(email);
        String normalizedIp = normalizeIp(clientIp);
        if (normalizedEmail == null && normalizedIp == null) {
            return false;
        }
        List<String> lockKeys = buildLockKeys(normalizedEmail, normalizedIp);
        try {
            Long existingCount = redisTemplate.countExistingKeys(lockKeys);
            if (existingCount == null) {
                log.error("[BruteForce] Redis returned null while checking login lock");
                throw new AuthSecurityStateUnavailableException("check login lock");
            }
            return existingCount > 0;
        } catch (AuthSecurityStateUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("[BruteForce] Redis unavailable while checking login lock: {}", ex.getMessage());
            throw new AuthSecurityStateUnavailableException("check login lock", ex);
        }
    }

    @Override
    public void recordFailedAttempt(String email, String clientIp) {
        String normalizedEmail = EmailNormalizer.canonicalize(email);
        String normalizedIp = normalizeIp(clientIp);
        if (normalizedEmail == null && normalizedIp == null) {
            return;
        }
        try {
            List<AttemptScope> scopes = buildRecordScopes(normalizedEmail, normalizedIp);
            for (AttemptScope scope : scopes) {
                Long result = redisTemplate.execute(
                        RECORD_ATTEMPT_SCRIPT,
                        List.of(scope.attemptKey(), scope.lockKey()),
                        String.valueOf(ATTEMPT_WINDOW.toSeconds()),
                        String.valueOf(scope.threshold()),
                        String.valueOf(LOCK_DURATION.toSeconds())
                );
                if (result == null || result < 0L) {
                    log.error("[BruteForce] Redis returned invalid script result ({}) for scope={}",
                            result, scope.name());
                    throw new AuthSecurityStateUnavailableException("record failed login attempt");
                }
                if (result == 1L) {
                    log.warn("[BruteForce] Login temporarily locked for {}m (scope={}, email={})",
                            LOCK_DURATION.toMinutes(), scope.name(), EmailNormalizer.mask(normalizedEmail));
                }
            }
        } catch (AuthSecurityStateUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("[BruteForce] Redis unavailable while recording failed login attempt: {}", ex.getMessage());
            throw new AuthSecurityStateUnavailableException("record failed login attempt", ex);
        }
    }

    @Override
    public void clearFailedAttempts(String email, String clientIp) {
        String normalizedEmail = EmailNormalizer.canonicalize(email);
        String normalizedIp = normalizeIp(clientIp);
        if (normalizedEmail == null) {
            return;
        }
        List<String> keysToClear = buildClearKeys(normalizedEmail, normalizedIp);
        try {
            Long deleted = redisTemplate.delete(keysToClear);
            if (deleted == null) {
                log.warn("[BruteForce] Redis returned null while clearing failed login attempts for email={}",
                        EmailNormalizer.mask(normalizedEmail));
            }
        } catch (Exception ex) {
            // Option A: password has already been verified; log and preserve login availability.
            log.warn("[BruteForce] Redis unavailable while clearing failed login attempts for email={}: {}",
                    EmailNormalizer.mask(normalizedEmail), ex.getMessage());
        }
    }

    private List<String> buildLockKeys(String normalizedEmail, String normalizedIp) {
        List<String> keys = new ArrayList<>(3);
        String emailHash = hashOrNull(normalizedEmail);
        String ipHash = hashOrNull(normalizedIp);
        if (emailHash != null && ipHash != null) {
            keys.add(lockKey(pairTag(emailHash, ipHash)));
        }
        if (ipHash != null) {
            keys.add(lockKey(ipTag(ipHash)));
        }
        if (emailHash != null) {
            keys.add(lockKey(accountTag(emailHash)));
        }
        return keys;
    }

    private List<AttemptScope> buildRecordScopes(String normalizedEmail, String normalizedIp) {
        List<AttemptScope> scopes = new ArrayList<>(3);
        String emailHash = hashOrNull(normalizedEmail);
        String ipHash = hashOrNull(normalizedIp);
        if (emailHash != null && ipHash != null) {
            String tag = pairTag(emailHash, ipHash);
            scopes.add(new AttemptScope("pair", attemptKey(tag), lockKey(tag), MAX_PAIR_ATTEMPTS));
            scopes.add(new AttemptScope("ip", attemptKey(ipTag(ipHash)), lockKey(ipTag(ipHash)), MAX_IP_ATTEMPTS));
            scopes.add(new AttemptScope(
                    "account",
                    attemptKey(accountTag(emailHash)),
                    lockKey(accountTag(emailHash)),
                    MAX_DISTRIBUTED_EMAIL_ATTEMPTS
            ));
            return scopes;
        }
        if (emailHash != null) {
            String tag = accountTag(emailHash);
            scopes.add(new AttemptScope("account", attemptKey(tag), lockKey(tag), MAX_PAIR_ATTEMPTS));
        } else if (ipHash != null) {
            String tag = ipTag(ipHash);
            scopes.add(new AttemptScope("ip", attemptKey(tag), lockKey(tag), MAX_IP_ATTEMPTS));
        }
        return scopes;
    }

    private List<String> buildClearKeys(String normalizedEmail, String normalizedIp) {
        List<String> keys = new ArrayList<>(4);
        String emailHash = hashOrNull(normalizedEmail);
        String ipHash = hashOrNull(normalizedIp);
        if (emailHash != null && ipHash != null) {
            String pairTag = pairTag(emailHash, ipHash);
            keys.add(attemptKey(pairTag));
            keys.add(lockKey(pairTag));
        }
        if (emailHash != null) {
            String accountTag = accountTag(emailHash);
            keys.add(attemptKey(accountTag));
            keys.add(lockKey(accountTag));
        }
        return keys;
    }

    private static String normalizeIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return null;
        }
        return clientIp.trim();
    }

    private static String hashOrNull(String value) {
        return value == null ? null : TokenHashUtils.sha256Hex(value);
    }

    private static String pairTag(String emailHash, String ipHash) {
        return "{pair:" + emailHash + ":" + ipHash + "}";
    }

    private static String ipTag(String ipHash) {
        return "{ip:" + ipHash + "}";
    }

    private static String accountTag(String emailHash) {
        return "{acct:" + emailHash + "}";
    }

    private static String attemptKey(String tag) {
        return ATTEMPT_PREFIX + tag;
    }

    private static String lockKey(String tag) {
        return LOCKED_PREFIX + tag;
    }

    private static DefaultRedisScript<Long> createRecordAttemptScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setResultType(Long.class);
        script.setScriptText("""
                local current = redis.call('INCR', KEYS[1])
                local ttl = redis.call('TTL', KEYS[1])
                if current == 1 or ttl < 0 then
                    local expired = redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
                    if expired == 0 then
                        return -1
                    end
                end
                if current >= tonumber(ARGV[2]) then
                    redis.call('SET', KEYS[2], 'locked', 'EX', tonumber(ARGV[3]))
                    redis.call('DEL', KEYS[1])
                    return 1
                end
                return 0
                """);
        return script;
    }

    private record AttemptScope(String name, String attemptKey, String lockKey, int threshold) {
    }
}
