package com.searchjob.chat.adapter.out.messaging;

import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.port.out.ChatRateLimitPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.util.List;

import java.time.Duration;

/**
 * Lightweight fixed-window Redis rate limiter protecting chat endpoints against message floods.
 */
@Component
public class RedisChatRateLimitAdapter implements ChatRateLimitPort {

    // A single Redis operation prevents an interrupted request from leaving a permanent quota key.
    private static final DefaultRedisScript<Long> BULK_COUNT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 or redis.call('TTL', KEYS[1]) < 0 then
                redis.call('EXPIRE', KEYS[1], 60)
            end
            return count
            """, Long.class);

    private static final String KEY_PREFIX = "chat:rl:";

    private final StringRedisTemplate redis;
    private final int maxMessages;
    private final Duration window;
    private final int maxBatches;

    public RedisChatRateLimitAdapter(
            StringRedisTemplate redis,
            @Value("${chat.limits.rate-limit-max-messages:15}") int maxMessages,
            @Value("${chat.limits.bulk-per-minute:3}") int maxBatches,
            @Value("${chat.limits.rate-limit-window-seconds:10}") long windowSeconds) {
        this.redis = redis;
        this.maxBatches = Math.max(1, maxBatches);
        this.maxMessages = Math.max(1, maxMessages);
        this.window = Duration.ofSeconds(Math.max(1, windowSeconds));
    }

    @Override
    public void checkSendAllowed(String userId) {
        String key = KEY_PREFIX + userId;
        try {
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, window);
            }
            if (count != null && count > maxMessages) {
                throw new ChatDomainException(ChatErrorCode.CHAT_RATE_LIMITED,
                        "Bạn gửi tin nhắn quá nhanh, vui lòng thử lại sau vài giây");
            }
        } catch (ChatDomainException rateLimited) {
            throw rateLimited;
        } catch (RuntimeException ignored) {
            // Keep ordinary conversations available during a transient Redis outage.
        }
    }

    @Override
    public void checkBulkAllowed(String userId) {
        try {
            Long count = redis.execute(BULK_COUNT, List.of(KEY_PREFIX + "bulk:" + userId));
            if (count == null) throw new IllegalStateException("No Redis result");
            if (count > maxBatches) {
                throw new ChatDomainException(ChatErrorCode.CHAT_RATE_LIMITED,
                        "Đã vượt giới hạn gửi hàng loạt. Vui lòng thử lại sau một phút");
            }
        } catch (ChatDomainException rateLimited) {
            throw rateLimited;
        } catch (RuntimeException unavailable) {
            throw new ChatDomainException(ChatErrorCode.UPSTREAM_UNAVAILABLE,
                    "Không thể kiểm tra giới hạn gửi hàng loạt");
        }
    }
}
