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
    public static final String RECALLED_PREVIEW_TEXT = "Tin nhắn đã được thu hồi";

    public static LastMessagePreview fromMessage(ChatMessage message) {
        String preview = previewTextOf(message);
        return new LastMessagePreview(message.id(), message.senderId(), preview, message.createdAt());
    }

    public static String previewTextOf(ChatMessage message) {
        if (message.isDeleted()) {
            return RECALLED_PREVIEW_TEXT;
        }
        String content = message.content() == null ? "" : message.content();
        return content.length() <= MAX_PREVIEW_CHARS
                ? content
                : content.substring(0, MAX_PREVIEW_CHARS - 1) + "…";
    }
}
