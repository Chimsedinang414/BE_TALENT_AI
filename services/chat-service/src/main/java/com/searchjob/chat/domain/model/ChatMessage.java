package com.searchjob.chat.domain.model;

import java.time.Instant;

/**
 * Immutable domain model of a single chat message.
 */
public record ChatMessage(
        String id,
        String conversationId,
        String senderId,
        String clientMessageId,
        MessageType type,
        String content,
        Instant createdAt,
        Instant expireAt,
        InterviewUpdate interview,
        Instant editedAt,
        Instant deletedAt
) {
    public static final int MAX_CONTENT_LENGTH = 2000;

    public ChatMessage(
            String id,
            String conversationId,
            String senderId,
            String clientMessageId,
            MessageType type,
            String content,
            Instant createdAt,
            Instant expireAt,
            InterviewUpdate interview) {
        this(id, conversationId, senderId, clientMessageId, type, content, createdAt, expireAt, interview, null, null);
    }

    public static ChatMessage createText(
            String conversationId,
            String senderId,
            String clientMessageId,
            String sanitizedContent,
            Instant now,
            Instant expireAt) {
        return new ChatMessage(
                TimeOrderedIdGenerator.nextId(),
                conversationId,
                senderId,
                clientMessageId,
                MessageType.TEXT,
                sanitizedContent,
                now,
                expireAt,
                null,
                null,
                null
        );
    }

    public boolean isEdited() {
        return editedAt != null;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public ChatMessage withEditedContent(String sanitizedContent, Instant editedTime) {
        return new ChatMessage(
                id,
                conversationId,
                senderId,
                clientMessageId,
                type,
                sanitizedContent,
                createdAt,
                expireAt,
                interview,
                editedTime,
                deletedAt
        );
    }

    public ChatMessage withDeleted(Instant deletedTime) {
        return new ChatMessage(
                id,
                conversationId,
                senderId,
                clientMessageId,
                type,
                "",
                createdAt,
                expireAt,
                interview,
                null,
                deletedTime
        );
    }
}
