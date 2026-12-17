package com.searchjob.notification.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("notification_devices")
@CompoundIndex(name = "device_recipient_idx", def = "{'recipientId': 1, 'updatedAt': -1}")
public class NotificationDevice {
    @Id
    public String id;
    public String recipientId;
    public String token;
    public String installationId;
    public String platform;
    public Instant createdAt;
    public Instant updatedAt;
}
