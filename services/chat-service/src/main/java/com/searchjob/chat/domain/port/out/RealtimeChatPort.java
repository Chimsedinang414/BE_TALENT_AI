package com.searchjob.chat.domain.port.out;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.searchjob.chat.domain.model.InterviewUpdate;
import com.searchjob.chat.domain.model.AttachedJob;
import com.searchjob.chat.domain.model.JobContext;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.MessageType;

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

    /**
     * Wire-safe message projection aligned with REST {@code MessageResponse} (omits internal TTL {@code expireAt}).
     */
    record RealtimeMessagePayload(
            String id,
            String conversationId,
            String senderId,
            String clientMessageId,
            MessageType type,
            String content,
            Instant createdAt,
            boolean edited,
            Instant editedAt,
            boolean deleted,
            Instant deletedAt,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            InterviewUpdate interview,
            @JsonInclude(JsonInclude.Include.NON_NULL) JobContext context,
            @JsonInclude(JsonInclude.Include.NON_NULL) AttachedJob attachedJob
    ) {
        public static RealtimeMessagePayload from(ChatMessage message) {
            return new RealtimeMessagePayload(
                    message.id(),
                    message.conversationId(),
                    message.senderId(),
                    message.clientMessageId(),
                    message.type(),
                    message.content(),
                    message.createdAt(),
                    message.isEdited(),
                    message.editedAt(),
                    message.isDeleted(),
                    message.deletedAt(),
                    message.interview(), message.context(), message.attachedJob());
        }
    }
}
