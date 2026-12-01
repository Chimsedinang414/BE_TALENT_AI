package com.searchjob.notification.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Map;

/** Per-user channel preferences. Missing type entries use the platform defaults (enabled). */
@Document("notification_preferences")
public class NotificationPreferences {
    @Id
    public String recipientId;

    public Map<String, Channels> preferences;

    public record Channels(boolean inApp, boolean email, boolean push) {
        public static Channels enabledByDefault() {
            return new Channels(true, true, true);
        }
    }
}
