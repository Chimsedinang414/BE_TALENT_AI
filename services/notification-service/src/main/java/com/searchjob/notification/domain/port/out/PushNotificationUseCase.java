package com.searchjob.notification.domain.port.out;

import com.searchjob.notification.entity.Notification;

public interface PushNotificationUseCase {
    void enqueue(Notification notification, String eventKey);
}
