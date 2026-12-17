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

    Optional<ChatMessage> findByClientId(String conversationId, String senderId, String clientId);

    Optional<ChatMessage> findByIdAndConversationId(String messageId, String conversationId);

    /**
     * Atomically updates a non-deleted text message owned by {@code senderId}.
     */
    Optional<ChatMessage> updateContent(
            String conversationId,
            String messageId,
            String senderId,
            String newContent,
            Instant editedAt);

    /**
     * Atomically recalls (soft-deletes and wipes content of) a text message owned by {@code senderId}.
     */
    Optional<ChatMessage> markDeleted(
            String conversationId,
            String messageId,
            String senderId,
            Instant deletedAt);

    CursorPage<ChatMessage> findBefore(String conversationId, String beforeMessageId, int limit);

    CursorPage<ChatMessage> findAfter(String conversationId, String afterMessageId, int limit);

    record PersistMessageResult(ChatMessage message, boolean newlyCreated) {}
}
