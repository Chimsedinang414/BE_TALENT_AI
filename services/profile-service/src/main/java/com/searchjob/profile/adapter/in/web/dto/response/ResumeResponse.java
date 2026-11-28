package com.searchjob.profile.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.searchjob.profile.domain.model.Resume;

import java.time.Instant;

/** Web response DTO matching the JSON serialization contract of candidate resumes (CVs). */
public record ResumeResponse(
        String id,
        String userId,
        String cvId,
        String fileUrl,
        String storageProvider,
        String cloudinaryPublicId,
        String fileName,
        String cvTitle,
        String contentType,
        long sizeBytes,
        int version,
        @JsonProperty("isDefault") boolean isDefault,
        String parsingStatus,
        Instant parsedAt,
        Instant createdAt
) {
    public static ResumeResponse from(Resume resume) {
        return new ResumeResponse(
                resume.getId(),
                resume.getUserId(),
                resume.getCvId(),
                resume.getFileUrl(),
                resume.getStorageProvider(),
                resume.getCloudinaryPublicId(),
                resume.getFileName(),
                resume.getCvTitle(),
                resume.getContentType(),
                resume.getSizeBytes(),
                resume.getVersion(),
                resume.isDefault(),
                resume.getParsingStatus(),
                resume.getParsedAt(),
                resume.getCreatedAt()
        );
    }
}
