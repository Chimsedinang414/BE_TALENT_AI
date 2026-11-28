package com.searchjob.notification.domain.port.in;

import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.Notification;

/**
 * Inbound port: notification use cases.
 */
public interface NotificationUseCase {

    Notification create(CreateNotificationRequest request);

    NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size);

    long getUnreadCount(String recipientId);

    NotificationResponse markAsRead(String recipientId, String id);

    long markAllAsRead(String recipientId);
}
