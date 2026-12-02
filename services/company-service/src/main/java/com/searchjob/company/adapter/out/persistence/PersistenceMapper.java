package com.searchjob.company.adapter.out.persistence;

import jakarta.persistence.EntityManager;

/** Explicit mapping keeps persistence metadata and managed entities outside the core. */
public final class PersistenceMapper {
    private PersistenceMapper() {}

    public static com.searchjob.company.domain.model.AuditLog toDomain(com.searchjob.company.adapter.out.persistence.entity.AuditLog source) {
        if (source == null) return null;
        var target = new com.searchjob.company.domain.model.AuditLog();
        target.setId(source.getId());
        target.setActorId(source.getActorId());
        target.setActorRole(source.getActorRole());
        target.setAction(source.getAction());
        target.setResourceType(source.getResourceType());
        target.setResourceId(source.getResourceId());
        target.setDescription(source.getDescription());
        target.setOldValue(source.getOldValue());
        target.setNewValue(source.getNewValue());
        target.setIpAddress(source.getIpAddress());
        target.setUserAgent(source.getUserAgent());
        target.setCreatedAt(source.getCreatedAt());
        return target;
    }

    public static com.searchjob.company.adapter.out.persistence.entity.AuditLog toEntity(com.searchjob.company.domain.model.AuditLog source, EntityManager em) {
        if (source == null) return null;
        var target = new com.searchjob.company.adapter.out.persistence.entity.AuditLog();
        target.setId(source.getId());
        target.setActorId(source.getActorId());
        target.setActorRole(source.getActorRole());
        target.setAction(source.getAction());
        target.setResourceType(source.getResourceType());
        target.setResourceId(source.getResourceId());
        target.setDescription(source.getDescription());
        target.setOldValue(source.getOldValue());
        target.setNewValue(source.getNewValue());
        target.setIpAddress(source.getIpAddress());
        target.setUserAgent(source.getUserAgent());
        target.setCreatedAt(source.getCreatedAt());
        return target;
    }

    public static com.searchjob.company.domain.model.Company toDomain(com.searchjob.company.adapter.out.persistence.entity.Company source) {
        if (source == null) return null;
        var target = new com.searchjob.company.domain.model.Company();
        target.setId(source.getId());
        target.setVersion(source.getVersion());
        target.setName(source.getName());
        target.setUserId(source.getUserId());
        target.setVerificationStatus(source.getVerificationStatus());
        target.setStatus(source.getStatus());
        target.setSuspendedAt(source.getSuspendedAt());
        target.setSuspendedReason(source.getSuspendedReason());
        target.setSuspendedBy(source.getSuspendedBy());
        target.setLogoUrl(source.getLogoUrl());
        target.setCoverImageUrl(source.getCoverImageUrl());
        target.setLogoPublicId(source.getLogoPublicId());
        target.setCoverImagePublicId(source.getCoverImagePublicId());
        target.setDescription(source.getDescription());
        target.setTaxCode(source.getTaxCode());
        target.setWebsite(source.getWebsite());
        target.setCompanySize(source.getCompanySize());
        target.setFoundedYear(source.getFoundedYear());
        target.setContactEmail(source.getContactEmail());
        target.setContactPhone(source.getContactPhone());
        target.setAddress(source.getAddress());
        target.setLocation(toDomain(source.getLocation()));
        target.setIndustry(toDomain(source.getIndustry()));
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public static com.searchjob.company.adapter.out.persistence.entity.Company toEntity(com.searchjob.company.domain.model.Company source, EntityManager em) {
        if (source == null) return null;
        var target = new com.searchjob.company.adapter.out.persistence.entity.Company();
        target.setId(source.getId());
        target.setVersion(source.getVersion());
        target.setName(source.getName());
        target.setUserId(source.getUserId());
        target.setVerificationStatus(source.getVerificationStatus());
        target.setStatus(source.getStatus());
        target.setSuspendedAt(source.getSuspendedAt());
        target.setSuspendedReason(source.getSuspendedReason());
        target.setSuspendedBy(source.getSuspendedBy());
        target.setLogoUrl(source.getLogoUrl());
        target.setCoverImageUrl(source.getCoverImageUrl());
        target.setLogoPublicId(source.getLogoPublicId());
        target.setCoverImagePublicId(source.getCoverImagePublicId());
        target.setDescription(source.getDescription());
        target.setTaxCode(source.getTaxCode());
        target.setWebsite(source.getWebsite());
        target.setCompanySize(source.getCompanySize());
        target.setFoundedYear(source.getFoundedYear());
        target.setContactEmail(source.getContactEmail());
        target.setContactPhone(source.getContactPhone());
        target.setAddress(source.getAddress());
        target.setLocation(source.getLocation() == null ? null : em.getReference(com.searchjob.company.adapter.out.persistence.entity.Location.class, source.getLocation().getId()));
        target.setIndustry(source.getIndustry() == null ? null : em.getReference(com.searchjob.company.adapter.out.persistence.entity.Industry.class, source.getIndustry().getId()));
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public static com.searchjob.company.domain.model.CompanyAsset toDomain(com.searchjob.company.adapter.out.persistence.entity.CompanyAsset source) {
        if (source == null) return null;
        var target = new com.searchjob.company.domain.model.CompanyAsset();
        target.setId(source.getId());
        target.setCompany(toDomain(source.getCompany()));
        target.setCompanyName(source.getCompanyName());
        target.setKind(source.getKind());
        target.setSourceFormat(source.getSourceFormat());
        target.setMimeType(source.getMimeType());
        target.setOriginalFilename(source.getOriginalFilename());
        target.setOriginalFilePath(source.getOriginalFilePath());
        target.setNormalizedFilePath(source.getNormalizedFilePath());
        target.setSourceUrl(source.getSourceUrl());
        target.setCloudinaryUrl(source.getCloudinaryUrl());
        target.setCloudinaryPublicId(source.getCloudinaryPublicId());
        target.setLicense(source.getLicense());
        target.setSha256(source.getSha256());
        target.setFileSizeBytes(source.getFileSizeBytes());
        target.setOriginalWidth(source.getOriginalWidth());
        target.setOriginalHeight(source.getOriginalHeight());
        target.setNormalizedWidth(source.getNormalizedWidth());
        target.setNormalizedHeight(source.getNormalizedHeight());
        target.setPrimary(source.isPrimary());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public static com.searchjob.company.adapter.out.persistence.entity.CompanyAsset toEntity(com.searchjob.company.domain.model.CompanyAsset source, EntityManager em) {
        if (source == null) return null;
        var target = new com.searchjob.company.adapter.out.persistence.entity.CompanyAsset();
        target.setId(source.getId());
        target.setCompany(source.getCompany() == null ? null : em.getReference(com.searchjob.company.adapter.out.persistence.entity.Company.class, source.getCompany().getId()));
        target.setCompanyName(source.getCompanyName());
        target.setKind(source.getKind());
        target.setSourceFormat(source.getSourceFormat());
        target.setMimeType(source.getMimeType());
        target.setOriginalFilename(source.getOriginalFilename());
        target.setOriginalFilePath(source.getOriginalFilePath());
        target.setNormalizedFilePath(source.getNormalizedFilePath());
        target.setSourceUrl(source.getSourceUrl());
        target.setCloudinaryUrl(source.getCloudinaryUrl());
        target.setCloudinaryPublicId(source.getCloudinaryPublicId());
        target.setLicense(source.getLicense());
        target.setSha256(source.getSha256());
        target.setFileSizeBytes(source.getFileSizeBytes());
        target.setOriginalWidth(source.getOriginalWidth());
        target.setOriginalHeight(source.getOriginalHeight());
        target.setNormalizedWidth(source.getNormalizedWidth());
        target.setNormalizedHeight(source.getNormalizedHeight());
        target.setPrimary(source.isPrimary());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public static com.searchjob.company.domain.model.CompanyDocument toDomain(com.searchjob.company.adapter.out.persistence.entity.CompanyDocument source) {
        if (source == null) return null;
        var target = new com.searchjob.company.domain.model.CompanyDocument();
        target.setId(source.getId());
        target.setCompany(toDomain(source.getCompany()));
        target.setDocumentType(source.getDocumentType());
        target.setFileName(source.getFileName());
        target.setFileUrl(source.getFileUrl());
        target.setFileSize(source.getFileSize());
        target.setMimeType(source.getMimeType());
        target.setStatus(source.getStatus());
        target.setRejectionReason(source.getRejectionReason());
        target.setUploadedAt(source.getUploadedAt());
        target.setVerifiedAt(source.getVerifiedAt());
        return target;
    }

    public static com.searchjob.company.adapter.out.persistence.entity.CompanyDocument toEntity(com.searchjob.company.domain.model.CompanyDocument source, EntityManager em) {
        if (source == null) return null;
        var target = new com.searchjob.company.adapter.out.persistence.entity.CompanyDocument();
        target.setId(source.getId());
        target.setCompany(source.getCompany() == null ? null : em.getReference(com.searchjob.company.adapter.out.persistence.entity.Company.class, source.getCompany().getId()));
        target.setDocumentType(source.getDocumentType());
        target.setFileName(source.getFileName());
        target.setFileUrl(source.getFileUrl());
        target.setFileSize(source.getFileSize());
        target.setMimeType(source.getMimeType());
        target.setStatus(source.getStatus());
        target.setRejectionReason(source.getRejectionReason());
        target.setUploadedAt(source.getUploadedAt());
        target.setVerifiedAt(source.getVerifiedAt());
        return target;
    }

    public static com.searchjob.company.domain.model.Industry toDomain(com.searchjob.company.adapter.out.persistence.entity.Industry source) {
        if (source == null) return null;
        var target = new com.searchjob.company.domain.model.Industry();
        target.setId(source.getId());
        target.setName(source.getName());
        target.setDescription(source.getDescription());
        return target;
    }

    public static com.searchjob.company.adapter.out.persistence.entity.Industry toEntity(com.searchjob.company.domain.model.Industry source, EntityManager em) {
        if (source == null) return null;
        var target = new com.searchjob.company.adapter.out.persistence.entity.Industry();
        target.setId(source.getId());
        target.setName(source.getName());
        target.setDescription(source.getDescription());
        return target;
    }

    public static com.searchjob.company.domain.model.Location toDomain(com.searchjob.company.adapter.out.persistence.entity.Location source) {
        if (source == null) return null;
        var target = new com.searchjob.company.domain.model.Location();
        target.setId(source.getId());
        target.setName(source.getName());
        target.setRegion(source.getRegion());
        return target;
    }

    public static com.searchjob.company.adapter.out.persistence.entity.Location toEntity(com.searchjob.company.domain.model.Location source, EntityManager em) {
        if (source == null) return null;
        var target = new com.searchjob.company.adapter.out.persistence.entity.Location();
        target.setId(source.getId());
        target.setName(source.getName());
        target.setRegion(source.getRegion());
        return target;
    }

    public static com.searchjob.company.domain.model.UserReport toDomain(com.searchjob.company.adapter.out.persistence.entity.UserReport source) {
        if (source == null) return null;
        var target = new com.searchjob.company.domain.model.UserReport();
        target.setId(source.getId());
        target.setReporterUserId(source.getReporterUserId());
        target.setTargetType(source.getTargetType());
        target.setTargetId(source.getTargetId());
        target.setTargetTitle(source.getTargetTitle());
        target.setReason(source.getReason());
        target.setDescription(source.getDescription());
        target.setEvidenceUrl(source.getEvidenceUrl());
        target.setStatus(source.getStatus());
        target.setAdminNote(source.getAdminNote());
        target.setResolvedBy(source.getResolvedBy());
        target.setResolvedAt(source.getResolvedAt());
        target.setJobSnapshot(source.getJobSnapshot());
        target.setModeratedJobSnapshot(source.getModeratedJobSnapshot());
        target.setAction(source.getAction());
        target.setActionReason(source.getActionReason());
        target.setActionBy(source.getActionBy());
        target.setModerationLogId(source.getModerationLogId());
        target.setActionAt(source.getActionAt());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public static com.searchjob.company.adapter.out.persistence.entity.UserReport toEntity(com.searchjob.company.domain.model.UserReport source, EntityManager em) {
        if (source == null) return null;
        var target = new com.searchjob.company.adapter.out.persistence.entity.UserReport();
        target.setId(source.getId());
        target.setReporterUserId(source.getReporterUserId());
        target.setTargetType(source.getTargetType());
        target.setTargetId(source.getTargetId());
        target.setTargetTitle(source.getTargetTitle());
        target.setReason(source.getReason());
        target.setDescription(source.getDescription());
        target.setEvidenceUrl(source.getEvidenceUrl());
        target.setStatus(source.getStatus());
        target.setAdminNote(source.getAdminNote());
        target.setResolvedBy(source.getResolvedBy());
        target.setResolvedAt(source.getResolvedAt());
        target.setJobSnapshot(source.getJobSnapshot());
        target.setModeratedJobSnapshot(source.getModeratedJobSnapshot());
        target.setAction(source.getAction());
        target.setActionReason(source.getActionReason());
        target.setActionBy(source.getActionBy());
        target.setModerationLogId(source.getModerationLogId());
        target.setActionAt(source.getActionAt());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }
}
