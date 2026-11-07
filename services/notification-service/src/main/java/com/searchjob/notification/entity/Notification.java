package com.searchjob.notification.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.Map;

@Document("notifications")
@CompoundIndex(name = "recipient_created_idx", def = "{'recipient_id': 1, 'created_at': -1}")
@CompoundIndex(name = "recipient_read_idx", def = "{'recipient_id': 1, 'is_read': 1, 'created_at': -1}")
public class Notification {

    @Id
    public String id;

    @Indexed
    @Field("recipient_id")
    public String recipientId;

    @Field("recipient_email")
    public String recipientEmail;

    @Field("type")
    public String type;

    @Field("channel")
    public String channel = "in_app";

    @Field("status")
    public String status = "sent";

    @Field("subject")
    public String subject;

    @Field("body")
    public String body;

    @Field("action_url")
    public String actionUrl;

    @Field("metadata")
    public Map<String, Object> metadata;

    @Indexed
    @Field("is_read")
    public boolean read = false;

    @Field("read_at")
    public Instant readAt;

    @Field("sent_at")
    public Instant sentAt;

    @Indexed
    @Field("created_at")
    public Instant createdAt;
}

