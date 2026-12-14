package com.searchjob.chat.adapter.out.messaging;

import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.port.out.ChatRateLimitPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Lightweight fixed-window Redis rate limiter protecting chat endpoints against message floods.
 */
@Component
public class RedisChatRateLimitAdapter implements ChatRateLimitPort {

    private static final String KEY_PREFIX = "chat:rl:";

    private final StringRedisTemplate redis;
    private final int maxMessages;
    private final Duration window;

    public RedisChatRateLimitAdapter(
            StringRedisTemplate redis,
            @Value("${chat.limits.rate-limit-max-messages:15}") int maxMessages,
            @Value("${chat.limits.rate-limit-window-seconds:10}") long windowSeconds) {
        this.redis = redis;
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
            // Fail open on transient Redis unavailability so active conversations are not blocked.
        }
    }
}
