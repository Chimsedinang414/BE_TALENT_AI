package com.searchjob.chat.domain.model;

import java.time.Instant;

/**
 * Compact preview embedded in a conversation document for instant inbox rendering.
 */
public record LastMessagePreview(
        String id,
        String senderId,
        String preview,
        Instant createdAt
) {
    public static final int MAX_PREVIEW_CHARS = 120;

    public static LastMessagePreview fromMessage(ChatMessage message) {
        String content = message.content();
        String preview = content.length() <= MAX_PREVIEW_CHARS
                ? content
                : content.substring(0, MAX_PREVIEW_CHARS - 1) + "…";
        return new LastMessagePreview(message.id(), message.senderId(), preview, message.createdAt());
    }
}
