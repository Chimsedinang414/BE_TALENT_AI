package com.searchjob.company.domain.model;

import java.time.Instant;
import java.util.UUID;

public class CompanyDocument {
    private UUID id;
    private Company company;
    private CompanyDocumentType documentType;
    private String fileName;
    private String fileUrl;
    private Long fileSize;
    private String mimeType;
    private DocumentVerificationStatus status = DocumentVerificationStatus.PENDING;
    private String rejectionReason;
    private Instant uploadedAt;
    private Instant verifiedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public Company getCompany() { return company; }
    public void setCompany(Company company) { this.company = company; }

    public CompanyDocumentType getDocumentType() { return documentType; }
    public void setDocumentType(CompanyDocumentType documentType) { this.documentType = documentType; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getFileUrl() { return fileUrl; }
    public void setFileUrl(String fileUrl) { this.fileUrl = fileUrl; }

    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }

    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }

    public DocumentVerificationStatus getStatus() { return status; }
    public void setStatus(DocumentVerificationStatus status) { this.status = status; }

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }

    public Instant getUploadedAt() { return uploadedAt; }
    public void setUploadedAt(Instant uploadedAt) { this.uploadedAt = uploadedAt; }

    public Instant getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }
}
