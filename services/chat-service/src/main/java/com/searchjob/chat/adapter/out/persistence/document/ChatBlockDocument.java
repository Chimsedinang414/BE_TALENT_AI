package com.searchjob.chat.adapter.out.persistence.document;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/**
 * Compact pair-block document stored in {@code chat_blocks}.
 */
@Document(collection = "chat_blocks")
public class ChatBlockDocument {

    @Id
    public String id;

    @Field("candidateId")
    public String candidateId;

    @Field("recruiterId")
    public String recruiterId;
    public String companyId;

    @Field("createdAt")
    public Instant createdAt;
}
