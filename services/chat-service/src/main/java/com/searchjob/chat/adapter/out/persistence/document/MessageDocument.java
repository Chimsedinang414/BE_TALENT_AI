package com.searchjob.chat.adapter.out.persistence.document;

import com.searchjob.chat.domain.model.InterviewUpdate;
import com.searchjob.chat.domain.model.AttachedJob;
import com.searchjob.chat.domain.model.JobContext;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/**
 * Compact MongoDB document for {@code messages} (~250 bytes average footprint, auto-purged via TTL index on expireAt).
 */
@Document(collection = "messages")
public class MessageDocument {

    @Id
    public String id;

    @Field("convId")
    public String convId;

    @Field("senderId")
    public String senderId;

    @Field("clientMsgId")
    public String clientMsgId;

    @Field("type")
    public String type;

    @Field("content")
    public String content;

    public InterviewUpdate interview;
    public JobContext context;
    public AttachedJob attachedJob;

    @Field("createdAt")
    public Instant createdAt;

    @Field("editedAt")
    public Instant editedAt;

    @Field("deletedAt")
    public Instant deletedAt;

    @Field("expireAt")
    public Instant expireAt;
}
