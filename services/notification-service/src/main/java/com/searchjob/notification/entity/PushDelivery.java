package com.searchjob.notification.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Document("push_deliveries")
@CompoundIndex(name = "push_status_retry_idx", def = "{'status': 1, 'nextRetryAt': 1}")
public class PushDelivery {
    public static final String PENDING = "PENDING";
    public static final String SENDING = "SENDING";
    public static final String SKIPPED = "SKIPPED";
    public static final String SENT = "SENT";
    public static final String FAILED_PERMANENT = "FAILED_PERMANENT";

    @Id public String id;
    public String recipientId;
    public String notificationId;
    public String type;
    public String subject;
    public String body;
    public String actionUrl;
    public Map<String, String> data;
    // A null list denotes a delivery created before per-device tracking was introduced.
    public List<String> pendingDeviceIds;
    public String permanentError;
    public String claimId;
    public String status = PENDING;
    public int acceptedCount;
    public int retryCount;
    public int maxRetries = 5;
    public Instant nextRetryAt;
    public Instant createdAt;
    public Instant updatedAt;
    public String lastError;
}
