package com.searchjob.notification.adapter.out.messaging;

import com.searchjob.notification.dto.NotificationResponse;

public record RealtimeNotificationEnvelope(
        String recipientId,
        NotificationResponse notification,
        long unreadCount) {
}
