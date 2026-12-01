package com.searchjob.notification.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/**
 * Separate outbox-style document tracking idempotent email delivery and independent retries
 * decoupled from in-app notification persistence and Kafka offset commits.
 */
@Document("email_deliveries")
@CompoundIndex(name = "email_status_retry_idx", def = "{'status': 1, 'next_retry_at': 1}")
public class EmailDelivery {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_SENDING = "SENDING";
    public static final String STATUS_SENT = "SENT";
    public static final String STATUS_FAILED_PERMANENT = "FAILED_PERMANENT";

    @Id
    public String id;

    @Indexed
    @Field("notification_id")
    public String notificationId;

    @Indexed
    @Field("recipient_id")
    public String recipientId;

    @Field("recipient_email")
    public String recipientEmail;

    @Field("notification_type")
    public String notificationType;

    @Field("subject")
    public String subject;

    @Field("html_body")
    public String htmlBody;

    @Field("status")
    public String status = STATUS_PENDING;

    @Field("retry_count")
    public int retryCount = 0;

    @Field("max_retries")
    public int maxRetries = 5;

    @Field("next_retry_at")
    public Instant nextRetryAt;

    @Field("last_error")
    public String lastError;

    @Field("sent_at")
    public Instant sentAt;

    @Field("created_at")
    public Instant createdAt;

    @Field("updated_at")
    public Instant updatedAt;
}
