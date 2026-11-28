package com.searchjob.profile.adapter.out.persistence.document;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/** MongoDB document mapped to the {@code certificates} collection. */
@Document("certificates")
public class CertificateDocument {

    @Id
    private String id;
    @Field("user_id")
    @Indexed
    private String userId;
    private String name;
    private String issuer;
    @Field("credential_id")
    private String credentialId;
    @Field("credential_url")
    private String credentialUrl;
    @Field("attachment_url")
    private String attachmentUrl;
    @Field("attachment_public_id")
    private String attachmentPublicId;
    @Field("attachment_resource_type")
    private String attachmentResourceType;
    @Field("attachment_file_name")
    private String attachmentFileName;
    @Field("attachment_content_type")
    private String attachmentContentType;
    @Field("issued_at")
    private Instant issuedAt;
    @Field("expires_at")
    private Instant expiresAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getIssuer() { return issuer; }
    public void setIssuer(String issuer) { this.issuer = issuer; }
    public String getCredentialId() { return credentialId; }
    public void setCredentialId(String credentialId) { this.credentialId = credentialId; }
    public String getCredentialUrl() { return credentialUrl; }
    public void setCredentialUrl(String credentialUrl) { this.credentialUrl = credentialUrl; }
    public String getAttachmentUrl() { return attachmentUrl; }
    public void setAttachmentUrl(String attachmentUrl) { this.attachmentUrl = attachmentUrl; }
    public String getAttachmentPublicId() { return attachmentPublicId; }
    public void setAttachmentPublicId(String attachmentPublicId) { this.attachmentPublicId = attachmentPublicId; }
    public String getAttachmentResourceType() { return attachmentResourceType; }
    public void setAttachmentResourceType(String attachmentResourceType) { this.attachmentResourceType = attachmentResourceType; }
    public String getAttachmentFileName() { return attachmentFileName; }
    public void setAttachmentFileName(String attachmentFileName) { this.attachmentFileName = attachmentFileName; }
    public String getAttachmentContentType() { return attachmentContentType; }
    public void setAttachmentContentType(String attachmentContentType) { this.attachmentContentType = attachmentContentType; }
    public Instant getIssuedAt() { return issuedAt; }
    public void setIssuedAt(Instant issuedAt) { this.issuedAt = issuedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
}
