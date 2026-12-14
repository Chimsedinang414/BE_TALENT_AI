package com.searchjob.chat.domain.port.out;

import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.CursorPage;

import java.time.Instant;
import java.util.Optional;

/**
 * Outbound persistence port for chat messages.
 */
public interface MessageRepositoryPort {

    /**
     * Persists a message idempotently by {@code (conversationId, senderId, clientMessageId)}.
     */
    PersistMessageResult saveIdempotent(ChatMessage message);

    Optional<ChatMessage> findByIdAndConversationId(String messageId, String conversationId);

    CursorPage<ChatMessage> findBefore(String conversationId, String beforeMessageId, int limit);

    CursorPage<ChatMessage> findAfter(String conversationId, String afterMessageId, int limit);

    void shortenExpirationByConversationId(String conversationId, Instant newExpireAt);

    record PersistMessageResult(ChatMessage message, boolean newlyCreated) {}
}
