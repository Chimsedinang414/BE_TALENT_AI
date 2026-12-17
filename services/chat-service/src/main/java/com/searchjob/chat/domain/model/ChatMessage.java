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
        JobContext context,
        AttachedJob attachedJob
) {
    public static final int MAX_CONTENT_LENGTH = 2000;

    public static ChatMessage createText(
            String conversationId,
            String senderId,
            String clientMessageId,
            String sanitizedContent,
            Instant now,
            Instant expireAt,
            JobContext context, AttachedJob attachedJob) {
        return new ChatMessage(
                TimeOrderedIdGenerator.nextId(),
                conversationId,
                senderId,
                clientMessageId,
                MessageType.TEXT,
                sanitizedContent,
                now,
                expireAt,
                null, context, attachedJob
        );
    }
}
