package com.searchjob.notification.channel;

import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Dispatcher coordinating multi-channel notification transmission using Strategy pattern.
 */
@Component
public class NotificationChannelDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationChannelDispatcher.class);
    private final List<NotificationChannelSender> senders;

    public NotificationChannelDispatcher(List<NotificationChannelSender> senders) {
        this.senders = senders != null ? senders : List.of();
    }

    public void dispatch(Notification notification) {
        if (notification == null || notification.channel == null) {
            return;
        }

        NotificationChannel targetChannel = NotificationChannel.fromCode(notification.channel);
        boolean dispatched = false;

        for (NotificationChannelSender sender : senders) {
            if (sender.supports(targetChannel)) {
                try {
                    sender.send(notification);
                    dispatched = true;
                } catch (Exception e) {
                    log.error("[Dispatcher] Channel dispatch failed for sender {}: {}", sender.getClass().getSimpleName(), e.getMessage(), e);
                }
            }
        }

        if (!dispatched) {
            log.debug("[Dispatcher] No external delivery channel required for channel={}", notification.channel);
        }
    }
}
