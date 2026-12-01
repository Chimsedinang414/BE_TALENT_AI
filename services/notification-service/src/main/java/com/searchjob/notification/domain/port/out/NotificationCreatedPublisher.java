package com.searchjob.notification.domain.port.out;

import com.searchjob.notification.dto.NotificationResponse;

public interface NotificationCreatedPublisher {
    void publish(String recipientId, NotificationResponse notification, long unreadCount);
}
