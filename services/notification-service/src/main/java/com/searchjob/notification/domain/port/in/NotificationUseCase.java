package com.searchjob.notification.domain.port.in;

import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.dto.NotificationPreferencesResponse;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationPreferences;

/**
 * Inbound port: notification use cases.
 */
public interface NotificationUseCase {

    Notification create(CreateNotificationRequest request);

    NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size);

    default NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size, String afterId) {
        return getNotifications(recipientId, unreadOnly, page, size);
    }

    default NotificationPreferencesResponse getPreferences(String recipientId) {
        throw new UnsupportedOperationException("Notification preferences are not configured");
    }

    default NotificationPreferencesResponse updatePreferences(
            String recipientId, java.util.Map<String, NotificationPreferences.Channels> preferences) {
        throw new UnsupportedOperationException("Notification preferences are not configured");
    }

    default void disableEmailNotifications(String recipientId) {
        throw new UnsupportedOperationException("Notification preferences are not configured");
    }

    long getUnreadCount(String recipientId);

    NotificationResponse markAsRead(String recipientId, String id);

    long markAllAsRead(String recipientId);
}
