package com.searchjob.company.domain.model;

import java.time.Instant;
import java.util.UUID;

public class CompanyAsset {
    private UUID id;
    private Company company;
    private String companyName;
    private CompanyAssetKind kind = CompanyAssetKind.LOGO;
    private String sourceFormat;
    private String mimeType;
    private String originalFilename;
    private String originalFilePath;
    private String normalizedFilePath;
    private String sourceUrl;
    private String cloudinaryUrl;
    private String cloudinaryPublicId;
    private String license;
    private String sha256;
    private long fileSizeBytes;
    private Integer originalWidth;
    private Integer originalHeight;
    private Integer normalizedWidth;
    private Integer normalizedHeight;
    private boolean primary = true;
    private Instant createdAt;
    private Instant updatedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public Company getCompany() { return company; }
    public void setCompany(Company company) { this.company = company; }

    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }

    public CompanyAssetKind getKind() { return kind; }
    public void setKind(CompanyAssetKind kind) { this.kind = kind; }

    public String getSourceFormat() { return sourceFormat; }
    public void setSourceFormat(String sourceFormat) { this.sourceFormat = sourceFormat; }

    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }

    public String getOriginalFilename() { return originalFilename; }
    public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }

    public String getOriginalFilePath() { return originalFilePath; }
    public void setOriginalFilePath(String originalFilePath) { this.originalFilePath = originalFilePath; }

    public String getNormalizedFilePath() { return normalizedFilePath; }
    public void setNormalizedFilePath(String normalizedFilePath) { this.normalizedFilePath = normalizedFilePath; }

    public String getSourceUrl() { return sourceUrl; }
    public void setSourceUrl(String sourceUrl) { this.sourceUrl = sourceUrl; }

    public String getCloudinaryUrl() { return cloudinaryUrl; }
    public void setCloudinaryUrl(String cloudinaryUrl) { this.cloudinaryUrl = cloudinaryUrl; }

    public String getCloudinaryPublicId() { return cloudinaryPublicId; }
    public void setCloudinaryPublicId(String cloudinaryPublicId) { this.cloudinaryPublicId = cloudinaryPublicId; }

    public String getLicense() { return license; }
    public void setLicense(String license) { this.license = license; }

    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }

    public long getFileSizeBytes() { return fileSizeBytes; }
    public void setFileSizeBytes(long fileSizeBytes) { this.fileSizeBytes = fileSizeBytes; }

    public Integer getOriginalWidth() { return originalWidth; }
    public void setOriginalWidth(Integer originalWidth) { this.originalWidth = originalWidth; }

    public Integer getOriginalHeight() { return originalHeight; }
    public void setOriginalHeight(Integer originalHeight) { this.originalHeight = originalHeight; }

    public Integer getNormalizedWidth() { return normalizedWidth; }
    public void setNormalizedWidth(Integer normalizedWidth) { this.normalizedWidth = normalizedWidth; }

    public Integer getNormalizedHeight() { return normalizedHeight; }
    public void setNormalizedHeight(Integer normalizedHeight) { this.normalizedHeight = normalizedHeight; }

    public boolean isPrimary() { return primary; }
    public void setPrimary(boolean primary) { this.primary = primary; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
