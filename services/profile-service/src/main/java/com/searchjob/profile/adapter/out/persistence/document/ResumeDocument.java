package com.searchjob.profile.adapter.out.persistence.document;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/** MongoDB document mapped to the {@code resumes} collection. */
@Document("resumes")
public class ResumeDocument {

    @Id
    private String id;
    @Field("user_id")
    @Indexed
    private String userId;
    @Field("cv_id")
    @Indexed
    private String cvId;
    @Field("file_url")
    private String fileUrl;
    @Field("storage_provider")
    private String storageProvider = "CLOUDINARY";
    @Field("cloudinary_public_id")
    private String cloudinaryPublicId;
    @Field("file_name")
    private String fileName;
    @Field("cv_title")
    private String cvTitle;
    @Field("content_type")
    private String contentType;
    @Field("size_bytes")
    private long sizeBytes;
    private int version;
    @Field("is_default")
    private boolean isDefault;
    @Field("parsing_status")
    private String parsingStatus = "PENDING";
    @Field("parsed_at")
    private Instant parsedAt;
    @Field("created_at")
    private Instant createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getCvId() { return cvId; }
    public void setCvId(String cvId) { this.cvId = cvId; }
    public String getFileUrl() { return fileUrl; }
    public void setFileUrl(String fileUrl) { this.fileUrl = fileUrl; }
    public String getStorageProvider() { return storageProvider; }
    public void setStorageProvider(String storageProvider) { this.storageProvider = storageProvider; }
    public String getCloudinaryPublicId() { return cloudinaryPublicId; }
    public void setCloudinaryPublicId(String cloudinaryPublicId) { this.cloudinaryPublicId = cloudinaryPublicId; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getCvTitle() { return cvTitle; }
    public void setCvTitle(String cvTitle) { this.cvTitle = cvTitle; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(long sizeBytes) { this.sizeBytes = sizeBytes; }
    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean aDefault) { this.isDefault = aDefault; }
    public String getParsingStatus() { return parsingStatus; }
    public void setParsingStatus(String parsingStatus) { this.parsingStatus = parsingStatus; }
    public Instant getParsedAt() { return parsedAt; }
    public void setParsedAt(Instant parsedAt) { this.parsedAt = parsedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
