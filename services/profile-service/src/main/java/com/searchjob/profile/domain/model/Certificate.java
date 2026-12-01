package com.searchjob.profile.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Pure domain entity representing a professional certificate and optional attachment metadata.
 */
public class Certificate {

    private String id;
    private String userId;
    private String name;
    private String issuer;
    private String credentialId;
    private String credentialUrl;
    private String attachmentUrl;
    private String attachmentPublicId;
    private String attachmentResourceType;
    private String attachmentFileName;
    private String attachmentContentType;
    private Instant issuedAt;
    private Instant expiresAt;

    public Certificate() {
    }

    public static Certificate create(String userId, String name, String issuer, String credentialId,
                                     String credentialUrl, Instant issuedAt, Instant expiresAt) {
        Certificate certificate = new Certificate();
        certificate.id = UUID.randomUUID().toString();
        certificate.userId = userId;
        certificate.name = name;
        certificate.issuer = issuer;
        certificate.credentialId = credentialId;
        certificate.credentialUrl = credentialUrl;
        certificate.issuedAt = issuedAt;
        certificate.expiresAt = expiresAt;
        return certificate;
    }

    public void attachFile(String url, String publicId, String resourceType, String fileName, String contentType) {
        this.attachmentUrl = url;
        this.attachmentPublicId = publicId;
        this.attachmentResourceType = resourceType;
        this.attachmentFileName = fileName;
        this.attachmentContentType = contentType;
    }

    public void clearAttachment() {
        this.attachmentUrl = null;
        this.attachmentPublicId = null;
        this.attachmentResourceType = null;
        this.attachmentFileName = null;
        this.attachmentContentType = null;
    }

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
    public void setAttachmentResourceType(String attachmentResourceType) {
        this.attachmentResourceType = attachmentResourceType;
    }
    public String getAttachmentFileName() { return attachmentFileName; }
    public void setAttachmentFileName(String attachmentFileName) { this.attachmentFileName = attachmentFileName; }
    public String getAttachmentContentType() { return attachmentContentType; }
    public void setAttachmentContentType(String attachmentContentType) {
        this.attachmentContentType = attachmentContentType;
    }
    public Instant getIssuedAt() { return issuedAt; }
    public void setIssuedAt(Instant issuedAt) { this.issuedAt = issuedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
}
