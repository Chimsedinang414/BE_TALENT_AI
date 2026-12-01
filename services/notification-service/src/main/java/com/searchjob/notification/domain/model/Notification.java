package com.searchjob.notification.domain.model;

import java.time.Instant;
import java.util.Map;

/**
 * Pure domain model representing an in-app/multi-channel notification.
 * Free of MongoDB or framework annotations.
 */
public record Notification(
        String id,
        String recipientId,
        String recipientEmail,
        String type,
        String channel,
        String status,
        String subject,
        String body,
        String actionUrl,
        Map<String, Object> metadata,
        boolean read,
        Instant readAt,
        Instant sentAt,
        Instant createdAt
) {
}
