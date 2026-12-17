package com.searchjob.chat.domain.port.out;

/**
 * Outbound port for per-user message rate limiting.
 */
public interface ChatRateLimitPort {

    /**
     * Throws {@code ChatDomainException(CHAT_RATE_LIMITED)} when the sender exceeds the burst quota.
     */
    void checkSendAllowed(String userId);

    void checkBulkAllowed(String userId);
}
