package com.searchjob.chat.domain.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

/**
 * Outbound port for targeted WebSocket fan-out and lightweight Redis presence lookup.
 */
public interface RealtimeChatPort {

    boolean isUserOnline(String userId);

    /**
     * Batch presence lookup via Redis MGET to avoid N+1 roundtrips on inbox load.
     */
    Set<String> findOnlineUsers(Collection<String> userIds);

    void publishEventToUser(String recipientId, RealtimeChatEvent event);

    record RealtimeChatEvent(
            String eventType,
            String conversationId,
            Object payload,
            Instant timestamp
    ) {}
}
