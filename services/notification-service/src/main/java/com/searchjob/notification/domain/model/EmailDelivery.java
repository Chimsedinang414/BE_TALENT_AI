package com.searchjob.notification.domain.model;

import java.time.Instant;

/**
 * Pure domain model representing an asynchronous email delivery job.
 */
public record EmailDelivery(
        String id,
        String notificationId,
        String recipientId,
        String recipientEmail,
        String subject,
        String htmlBody,
        String status,
        int retryCount,
        int maxRetries,
        String lastError,
        Instant nextRetryAt,
        Instant sentAt,
        Instant createdAt,
        Instant updatedAt
) {
}
