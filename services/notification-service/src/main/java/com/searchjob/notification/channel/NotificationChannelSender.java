package com.searchjob.notification.channel;

import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationChannel;

/**
 * Strategy interface for dispatching notifications across distinct delivery channels
 * (e.g., In-App, Email, SMS, Web Push).
 */
public interface NotificationChannelSender {

    /**
     * Determines whether this sender handles the specified channel.
     */
    boolean supports(NotificationChannel channel);

    /**
     * Dispatches the notification through this channel.
     */
    void send(Notification notification);
}
