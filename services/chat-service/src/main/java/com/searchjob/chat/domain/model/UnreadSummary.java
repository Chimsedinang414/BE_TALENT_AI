package com.searchjob.chat.domain.model;

/**
 * Aggregated unread counters for Web/Mobile navigation badges.
 */
public record UnreadSummary(
        int unreadConversations,
        int totalUnreadMessages
) {
}
