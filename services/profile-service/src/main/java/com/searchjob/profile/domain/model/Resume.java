package com.searchjob.profile.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Pure domain entity representing a candidate resume (CV) version and storage metadata.
 */
public class Resume {

    public static final String STORAGE_CLOUDINARY = "CLOUDINARY";
    public static final String PARSING_PENDING = "PENDING";

    private String id;
    private String userId;
    private String cvId;
    private String fileUrl;
    private String storageProvider = STORAGE_CLOUDINARY;
    private String cloudinaryPublicId;
    private String fileName;
    private String cvTitle;
    private String contentType;
    private long sizeBytes;
    private int version;
    private boolean isDefault;
    private String parsingStatus = PARSING_PENDING;
    private Instant parsedAt;
    private Instant createdAt;

    public Resume() {
    }

    public static Resume createUploaded(
            String userId,
            String cvId,
            int version,
            MediaUploadResult uploadResult,
            String sanitizedFileName,
            String contentType,
            long sizeBytes,
            boolean markDefault,
            Instant now
    ) {
        Resume resume = new Resume();
        resume.id = UUID.randomUUID().toString();
        resume.userId = userId;
        resume.cvId = cvId;
        resume.fileUrl = uploadResult.secureUrl();
        resume.storageProvider = STORAGE_CLOUDINARY;
        resume.cloudinaryPublicId = uploadResult.publicId();
        resume.fileName = sanitizedFileName;
        resume.cvTitle = deriveTitleFromFileName(sanitizedFileName);
        resume.contentType = contentType;
        resume.sizeBytes = sizeBytes;
        resume.version = version;
        resume.isDefault = markDefault;
        resume.parsingStatus = PARSING_PENDING;
        resume.createdAt = now;
        return resume;
    }

    public void updateTitleIfPresent(String title) {
        if (title != null && !title.isBlank()) {
            this.cvTitle = title.trim();
        }
    }

    public void replaceFile(MediaUploadResult uploadResult, String sanitizedFileName,
                            String contentType, long sizeBytes, String title) {
        this.fileUrl = uploadResult.secureUrl();
        this.storageProvider = STORAGE_CLOUDINARY;
        this.cloudinaryPublicId = uploadResult.publicId();
        this.fileName = sanitizedFileName;
        if (title != null && !title.isBlank()) {
            this.cvTitle = title.trim();
        } else if (this.cvTitle == null || this.cvTitle.isBlank()) {
            this.cvTitle = deriveTitleFromFileName(sanitizedFileName);
        }
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
    }

    public static String deriveTitleFromFileName(String fileName) {
        return fileName.replaceFirst("[.][^.]+$", "").replace('_', ' ');
    }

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
