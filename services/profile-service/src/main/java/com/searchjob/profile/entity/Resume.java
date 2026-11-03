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

    /**
     * S3 object key when stored or backed up in S3-compatible storage.
     */
    @Field("object_key") public String objectKey;

    /**
     * Direct downloadable / viewable URL (Cloudinary secure_url or S3 presigned URL).
     */
    @Field("file_url") public String fileUrl;

    /**
     * Storage provider where the primary file lives ("CLOUDINARY" or "S3").
     */
    @Field("storage_provider") public String storageProvider = "CLOUDINARY";

    /**
     * Cloudinary public ID for asset management and deletion.
     */
    @Field("cloudinary_public_id") public String cloudinaryPublicId;

    @Field("file_name") public String fileName;
    @Field("cv_title") public String cvTitle;
    @Field("content_type") public String contentType;
    @Field("size_bytes") public long sizeBytes;
    public int version;
    @Field("is_default") public boolean isDefault;
    @Field("parsing_status") public String parsingStatus = "PENDING";
    @Field("parsed_at") public Instant parsedAt;
    @Field("created_at") public Instant createdAt;
}
