package com.searchjob.notification.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("email_suppressions")
public class EmailSuppression {
    @Id public String id;
    public String email;
    public String providerEventId;
    public String reason;
    public Instant createdAt;
    public Instant updatedAt;
}
