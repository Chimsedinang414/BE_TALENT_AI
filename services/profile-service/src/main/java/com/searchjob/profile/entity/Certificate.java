package com.searchjob.profile.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import java.time.Instant;

@Document("certificates")
public class Certificate {
    @Id public String id;
    @Field("user_id") @Indexed public String userId;
    public String name;
    public String issuer;
    @Field("credential_id") public String credentialId;
    @Field("credential_url") public String credentialUrl;
    @Field("attachment_url") public String attachmentUrl;
    @Field("attachment_public_id") public String attachmentPublicId;
    @Field("attachment_resource_type") public String attachmentResourceType;
    @Field("attachment_file_name") public String attachmentFileName;
    @Field("attachment_content_type") public String attachmentContentType;
    @Field("issued_at") public Instant issuedAt;
    @Field("expires_at") public Instant expiresAt;
}
