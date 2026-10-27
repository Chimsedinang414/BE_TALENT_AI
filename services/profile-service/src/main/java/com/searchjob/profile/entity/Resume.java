package com.searchjob.profile.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

@Document("resumes")
public class Resume {
    @Id public String id;
    @Field("user_id") @Indexed public String userId;
    @Field("cv_id") @Indexed public String cvId;
    @Field("object_key") public String objectKey;
    @Field("file_name") public String fileName;
    @Field("content_type") public String contentType;
    @Field("size_bytes") public long sizeBytes;
    public int version;
    @Field("is_default") public boolean isDefault;
    @Field("created_at") public Instant createdAt;
}
