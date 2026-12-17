package com.searchjob.notification.adapter.in.scheduler;

import com.searchjob.notification.repository.NotificationRepository;
import com.searchjob.notification.service.UnreadCountCache;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class UnreadCountReconciliationScheduler {
    private final NotificationRepository notifications;
    private final UnreadCountCache cache;

    public UnreadCountReconciliationScheduler(NotificationRepository notifications, UnreadCountCache cache) {
        this.notifications = notifications;
        this.cache = cache;
    }

    @Scheduled(
            fixedDelayString = "${notification.unread.reconcile-interval-ms:900000}",
            initialDelayString = "${notification.unread.reconcile-initial-delay-ms:900000}")
    public void reconcileCachedUsers() {
        cache.cachedUsers().forEach(userId -> cache.put(
                userId, notifications.countByRecipientIdAndReadFalse(userId)));
    }
}
